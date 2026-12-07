const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");

admin.initializeApp();

const db = admin.firestore();
const BOOTSTRAP_DOC_PATH = "appConfig/bootstrap";
const USERS_COLLECTION = "users";

/**
 * Checks whether the initial Admin account has already been created.
 * Reads the bootstrap lock document first, and falls back to checking for an
 * existing admin profile so manually provisioned admins also lock initial setup.
 */
exports.getAdminSetupStatus = onCall(async () => {
  const bootstrapRef = db.doc(BOOTSTRAP_DOC_PATH);
  const bootstrapSnap = await bootstrapRef.get();

  if (bootstrapSnap.exists && bootstrapSnap.data()?.adminInitialized === true) {
    return { adminExists: true };
  }

  const adminQuery = await db
    .collection(USERS_COLLECTION)
    .where("role", "==", "admin")
    .limit(1)
    .get();

  if (!adminQuery.empty) {
    const existingAdmin = adminQuery.docs[0];
    await bootstrapRef.set(
      {
        adminInitialized: true,
        adminUid: existingAdmin.id,
        initializedAt: Date.now(),
      },
      { merge: true }
    );
    return { adminExists: true };
  }

  return { adminExists: false };
});

/**
 * Securely creates the single initial Admin profile and assigns the `admin`
 * Firebase Auth custom claim. Runs inside a Firestore transaction to ensure
 * only one initial Admin can ever be created, and never accepts a client-supplied role.
 */
exports.initializeFirstAdmin = onCall(async (request) => {
  if (!request.auth) {
    throw new HttpsError(
      "unauthenticated",
      "Authentication is required to initialize the first admin."
    );
  }

  const uid = request.auth.uid;
  const email = (request.auth.token.email || "").trim();
  const rawName = request.data && typeof request.data.name === "string"
    ? request.data.name.trim()
    : "";

  if (!rawName || rawName.length < 2 || rawName.length > 100) {
    throw new HttpsError(
      "invalid-argument",
      "Full name must be between 2 and 100 characters."
    );
  }

  if (!email) {
    throw new HttpsError(
      "failed-precondition",
      "Authenticated account must have a verified email address."
    );
  }

  const bootstrapRef = db.doc(BOOTSTRAP_DOC_PATH);
  const userRef = db.collection(USERS_COLLECTION).doc(uid);
  const now = Date.now();

  await db.runTransaction(async (transaction) => {
    const bootstrapSnap = await transaction.get(bootstrapRef);
    if (bootstrapSnap.exists && bootstrapSnap.data()?.adminInitialized === true) {
      throw new HttpsError(
        "already-exists",
        "Initial admin setup has already been completed."
      );
    }

    const existingAdmins = await transaction.get(
      db.collection(USERS_COLLECTION).where("role", "==", "admin").limit(1)
    );
    if (!existingAdmins.empty) {
      transaction.set(bootstrapRef, {
        adminInitialized: true,
        adminUid: existingAdmins.docs[0].id,
        initializedAt: now,
      });
      throw new HttpsError(
        "already-exists",
        "An administrator account already exists."
      );
    }

    transaction.set(userRef, {
      uid,
      name: rawName,
      email,
      role: "admin",
      active: true,
      createdAt: now,
    });

    transaction.set(bootstrapRef, {
      adminInitialized: true,
      adminUid: uid,
      initializedAt: now,
    });
  });

  try {
    await admin.auth().setCustomUserClaims(uid, { role: "admin" });
    await admin.auth().updateUser(uid, { displayName: rawName });
  } catch (error) {
    // Roll back Firestore bootstrap state if assigning Admin Auth claims fails.
    await Promise.allSettled([userRef.delete(), bootstrapRef.delete()]);
    throw new HttpsError(
      "internal",
      "Failed to assign admin privileges via Firebase Admin SDK."
    );
  }

  return {
    success: true,
    uid,
    name: rawName,
    email,
    role: "admin",
    createdAt: now,
  };
});
