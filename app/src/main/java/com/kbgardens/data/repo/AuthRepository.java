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
import com.google.firebase.messaging.FirebaseMessaging;
import com.kbgardens.BuildConfig;
import com.kbgardens.data.model.User;

import java.util.HashMap;
import java.util.Map;

/**
 * Java repository handling Firebase Authentication, password resets,
 * profile resolution, and debug-only initial admin setup.
 */
public class AuthRepository {

    private static final String FN_GET_ADMIN_SETUP_STATUS = "getAdminSetupStatus";
    private static final String FN_INITIALIZE_FIRST_ADMIN = "initializeFirstAdmin";

    /**
     * Exception raised when Firebase Auth succeeds but no {@code users/{uid}}
     * profile document exists in Cloud Firestore.
     */
    public static class MissingUserProfileException extends IllegalStateException {
        private final String uid;
        @Nullable
        private final String email;

        public MissingUserProfileException(@NonNull String uid, @Nullable String email) {
            super("No society profile exists in Firestore for this account.");
            this.uid = uid;
            this.email = email;
        }

        @NonNull
        public String getUid() {
            return uid;
        }

        @Nullable
        public String getEmail() {
            return email;
        }
    }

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
     * Signs in an existing resident or admin and loads their {@code users/{uid}} profile.
     * Throws {@link MissingUserProfileException} if the Auth user has no Firestore profile.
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
                                    return Tasks.forException(
                                            new MissingUserProfileException(
                                                    firebaseUser.getUid(),
                                                    firebaseUser.getEmail()
                                            )
                                    );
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
     * Sends a Firebase password reset email to the given address.
     */
    @NonNull
    public Task<Void> sendPasswordResetEmail(@NonNull String email) {
        return getAuth().sendPasswordResetEmail(email.trim());
    }

    /**
     * Temporary debug-only helper that creates the first admin account using
     * Firebase Auth and writes {@code users/{uid}} with {@code role: "admin"}.
     *
     * <p>Tries the {@code initializeFirstAdmin} Cloud Function first when deployed;
     * if the function is not deployed ({@code NOT_FOUND}), falls back to writing the
     * {@code users/{uid}} document directly in debug builds.
     */
    @NonNull
    public Task<User> createDebugFirstAdmin(
            @NonNull String name,
            @NonNull String email,
            @NonNull String password
    ) {
        if (!BuildConfig.DEBUG) {
            return Tasks.forException(new SecurityException("First-time debug admin setup is disabled in release builds."));
        }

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
                                if (fnTask.isSuccessful()) {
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
                                }

                                Exception fnException = fnTask.getException();
                                boolean functionNotDeployed = fnException instanceof FirebaseFunctionsException
                                        && ((FirebaseFunctionsException) fnException).getCode() == FirebaseFunctionsException.Code.NOT_FOUND;

                                if (functionNotDeployed) {
                                    User adminUser = new User(
                                            firebaseUser.getUid(),
                                            trimmedName,
                                            trimmedEmail,
                                            null,
                                            null,
                                            User.ROLE_ADMIN,
                                            null,
                                            null,
                                            true,
                                            System.currentTimeMillis()
                                    );
                                    return firestoreRepository.saveUserProfile(adminUser)
                                            .continueWithTask(saveTask -> {
                                                if (!saveTask.isSuccessful()) {
                                                    Exception saveEx = saveTask.getException();
                                                    return firebaseUser.delete().continueWithTask(ignored -> {
                                                        getAuth().signOut();
                                                        return Tasks.forException(saveEx != null
                                                                ? saveEx
                                                                : new IllegalStateException("Failed to write admin profile to Firestore."));
                                                    });
                                                }
                                                return Tasks.forResult(adminUser);
                                            });
                                }

                                return firebaseUser.delete()
                                        .continueWithTask(ignored -> {
                                            getAuth().signOut();
                                            return Tasks.forException(fnException != null
                                                    ? fnException
                                                    : new IllegalStateException("Failed to assign admin role on server."));
                                        });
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

    /**
     * Fetches the device's current FCM token and stores it on {@code users/{uid}.fcmToken}.
     */
    @NonNull
    public Task<Void> syncCurrentUserFcmToken() {
        FirebaseUser currentUser = getCurrentFirebaseUser();
        if (currentUser == null) {
            return Tasks.forResult(null);
        }
        String uid = currentUser.getUid();
        return FirebaseMessaging.getInstance()
                .getToken()
                .continueWithTask(tokenTask -> {
                    if (!tokenTask.isSuccessful() || tokenTask.getResult() == null) {
                        Exception ex = tokenTask.getException();
                        return Tasks.forException(ex != null ? ex : new IllegalStateException("Unable to obtain FCM token."));
                    }
                    return firestoreRepository.updateUserFcmToken(uid, tokenTask.getResult());
                });
    }

    public void signOut() {
        getAuth().signOut();
    }
}
