package com.kbgardens.data.repo;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.functions.FirebaseFunctionsException;
import com.google.firebase.functions.HttpsCallableResult;
import com.kbgardens.data.model.User;

import java.util.HashMap;
import java.util.Map;

/**
 * Java repository handling Firebase Authentication, first-admin server-side
 * provisioning via Cloud Functions, and user profile resolution.
 */
public class AuthRepository {

    private static final String FN_GET_ADMIN_SETUP_STATUS = "getAdminSetupStatus";
    private static final String FN_INITIALIZE_FIRST_ADMIN = "initializeFirstAdmin";

    private final FirestoreRepository firestoreRepository;

    @Nullable
    private FirebaseAuth firebaseAuth;
    @Nullable
    private FirebaseFunctions firebaseFunctions;

    public AuthRepository() {
        this(new FirestoreRepository());
    }

    public AuthRepository(@NonNull FirestoreRepository firestoreRepository) {
        this.firestoreRepository = firestoreRepository;
    }

    public AuthRepository(
            @NonNull FirestoreRepository firestoreRepository,
            @NonNull FirebaseAuth firebaseAuth,
            @NonNull FirebaseFunctions firebaseFunctions
    ) {
        this.firestoreRepository = firestoreRepository;
        this.firebaseAuth = firebaseAuth;
        this.firebaseFunctions = firebaseFunctions;
    }

    @NonNull
    private FirebaseAuth getAuth() {
        if (firebaseAuth == null) {
            firebaseAuth = FirebaseAuth.getInstance();
        }
        return firebaseAuth;
    }

    @NonNull
    private FirebaseFunctions getFunctions() {
        if (firebaseFunctions == null) {
            firebaseFunctions = FirebaseFunctions.getInstance();
        }
        return firebaseFunctions;
    }

    /**
     * Checks whether Firebase has been initialized (i.e. {@code google-services.json}
     * was bundled in the APK).
     */
    public boolean isFirebaseConfigured(@NonNull Context context) {
        return !FirebaseApp.getApps(context).isEmpty();
    }

    @Nullable
    public FirebaseUser getCurrentFirebaseUser() {
        return getAuth().getCurrentUser();
    }

    /**
     * Determines whether an administrator account already exists.
     * Checks the read-only {@code appConfig/bootstrap} document first and falls back
     * to the {@code getAdminSetupStatus} Cloud Function when not yet initialized.
     */
    @NonNull
    public Task<Boolean> checkAdminExists() {
        return firestoreRepository.isFirstAdminInitialized()
                .continueWithTask(bootstrapTask -> {
                    if (!bootstrapTask.isSuccessful()) {
                        Exception ex = bootstrapTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to verify setup status."));
                    }
                    if (Boolean.TRUE.equals(bootstrapTask.getResult())) {
                        return Tasks.forResult(true);
                    }
                    return getFunctions()
                            .getHttpsCallable(FN_GET_ADMIN_SETUP_STATUS)
                            .call()
                            .continueWithTask(fnTask -> {
                                if (!fnTask.isSuccessful()) {
                                    Exception ex = fnTask.getException();
                                    if (ex instanceof FirebaseFunctionsException
                                            && ((FirebaseFunctionsException) ex).getCode() == FirebaseFunctionsException.Code.NOT_FOUND) {
                                        // Bootstrap doc does not exist and status function is not deployed yet.
                                        return Tasks.forResult(false);
                                    }
                                    return Tasks.forException(ex != null ? ex : new IllegalStateException("Unable to verify admin setup status."));
                                }
                                HttpsCallableResult result = fnTask.getResult();
                                Object rawData = result != null ? result.getData() : null;
                                if (rawData instanceof Map<?, ?>) {
                                    Object adminExists = ((Map<?, ?>) rawData).get("adminExists");
                                    return Tasks.forResult(Boolean.TRUE.equals(adminExists));
                                }
                                return Tasks.forResult(false);
                            });
                });
    }

    /**
     * Loads the currently authenticated user's profile from {@code users/{uid}}.
     */
    @NonNull
    public Task<User> getCurrentUserProfile() {
        FirebaseUser currentUser = getCurrentFirebaseUser();
        if (currentUser == null) {
            return Tasks.forResult(null);
        }
        return firestoreRepository.getUserProfile(currentUser.getUid());
    }

    /**
     * Signs in an existing resident or admin and loads their verified Firestore profile.
     */
    @NonNull
    public Task<User> signIn(@NonNull String email, @NonNull String password) {
        return getAuth()
                .signInWithEmailAndPassword(email.trim(), password)
                .continueWithTask(authTask -> {
                    if (!authTask.isSuccessful()) {
                        Exception ex = authTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Sign-in failed."));
                    }
                    AuthResult authResult = authTask.getResult();
                    FirebaseUser firebaseUser = authResult != null ? authResult.getUser() : null;
                    if (firebaseUser == null) {
                        return Tasks.forException(new IllegalStateException("Authenticated user missing."));
                    }
                    return firestoreRepository.getUserProfile(firebaseUser.getUid())
                            .continueWithTask(profileTask -> {
                                if (!profileTask.isSuccessful()) {
                                    getAuth().signOut();
                                    Exception ex = profileTask.getException();
                                    return Tasks.forException(ex != null ? ex : new IllegalStateException("Unable to load user profile."));
                                }
                                User user = profileTask.getResult();
                                if (user == null) {
                                    getAuth().signOut();
                                    return Tasks.forException(new IllegalStateException("No society profile found for this account. Contact administration."));
                                }
                                if (!user.isActive()) {
                                    getAuth().signOut();
                                    return Tasks.forException(new IllegalStateException("Your account is currently inactive. Contact administration."));
                                }
                                return Tasks.forResult(user);
                            });
                });
    }

    /**
     * Registers the first administrator via Firebase Authentication and securely
     * assigns the {@code admin} role + Firestore profile through the server-side
     * {@code initializeFirstAdmin} Cloud Function.
     *
     * <p>The client never sends a {@code role} field; the Cloud Function enforces
     * single-admin creation inside a Firestore transaction and sets custom claims
     * via the Firebase Admin SDK.
     */
    @NonNull
    public Task<User> registerFirstAdmin(
            @NonNull String name,
            @NonNull String email,
            @NonNull String password
    ) {
        String trimmedName = name.trim();
        String trimmedEmail = email.trim();

        return getAuth()
                .createUserWithEmailAndPassword(trimmedEmail, password)
                .continueWithTask(authTask -> {
                    if (!authTask.isSuccessful()) {
                        Exception ex = authTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Failed to create Firebase Auth account."));
                    }
                    AuthResult authResult = authTask.getResult();
                    FirebaseUser firebaseUser = authResult != null ? authResult.getUser() : null;
                    if (firebaseUser == null) {
                        return Tasks.forException(new IllegalStateException("Created user session is unavailable."));
                    }

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("name", trimmedName);

                    return getFunctions()
                            .getHttpsCallable(FN_INITIALIZE_FIRST_ADMIN)
                            .call(payload)
                            .continueWithTask(fnTask -> {
                                if (!fnTask.isSuccessful()) {
                                    Exception fnException = fnTask.getException();
                                    // Clean up the newly created Auth account if server-side bootstrap rejects it.
                                    return firebaseUser.delete()
                                            .continueWithTask(ignored -> {
                                                getAuth().signOut();
                                                return Tasks.forException(fnException != null
                                                        ? fnException
                                                        : new IllegalStateException("Failed to assign admin role on server."));
                                            });
                                }

                                // Force token refresh so the server-assigned `role: "admin"` custom claim is active immediately.
                                return firebaseUser.getIdToken(true)
                                        .continueWithTask(tokenTask ->
                                                firestoreRepository.getUserProfile(firebaseUser.getUid())
                                                        .continueWith(profileTask -> {
                                                            if (profileTask.isSuccessful() && profileTask.getResult() != null) {
                                                                return profileTask.getResult();
                                                            }
                                                            return buildUserFromCallableResult(
                                                                    fnTask.getResult(),
                                                                    firebaseUser.getUid(),
                                                                    trimmedName,
                                                                    trimmedEmail
                                                            );
                                                        })
                                        );
                            });
                });
    }

    @NonNull
    private User buildUserFromCallableResult(
            @Nullable HttpsCallableResult callableResult,
            @NonNull String uid,
            @NonNull String fallbackName,
            @NonNull String fallbackEmail
    ) {
        long createdAt = System.currentTimeMillis();
        String resolvedName = fallbackName;
        String resolvedEmail = fallbackEmail;

        Object rawData = callableResult != null ? callableResult.getData() : null;
        if (rawData instanceof Map<?, ?>) {
            Map<?, ?> map = (Map<?, ?>) rawData;
            Object nameVal = map.get("name");
            Object emailVal = map.get("email");
            Object createdAtVal = map.get("createdAt");
            if (nameVal instanceof String) {
                resolvedName = (String) nameVal;
            }
            if (emailVal instanceof String) {
                resolvedEmail = (String) emailVal;
            }
            if (createdAtVal instanceof Number) {
                createdAt = ((Number) createdAtVal).longValue();
            }
        }

        return new User(
                uid,
                resolvedName,
                resolvedEmail,
                null,
                null,
                User.ROLE_ADMIN,
                null,
                null,
                true,
                createdAt
        );
    }

    public void signOut() {
        getAuth().signOut();
    }
}
