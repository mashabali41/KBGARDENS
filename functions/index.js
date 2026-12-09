const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentCreated, onDocumentUpdated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const admin = require("firebase-admin");

admin.initializeApp();

const db = admin.firestore();
const BOOTSTRAP_DOC_PATH = "appConfig/bootstrap";
const USERS_COLLECTION = "users";
const BILLS_COLLECTION = "bills";
const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * Checks whether the initial Admin account has already been created.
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
 * Firebase Auth custom claim inside a Firestore transaction.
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

/**
 * Sends a push notification to all active users when a new announcement is created.
 */
exports.onAnnouncementCreated = onDocumentCreated(
  "announcements/{announcementId}",
  async (event) => {
    const data = event.data?.data();
    if (!data) return;

    const usersSnap = await db
      .collection(USERS_COLLECTION)
      .where("active", "==", true)
      .get();

    const tokens = [];
    usersSnap.forEach((doc) => {
      const token = doc.data()?.fcmToken;
      if (typeof token === "string" && token.trim().length > 0) {
        tokens.push(token.trim());
      }
    });

    if (tokens.length === 0) return;

    const priority = (data.priority || "NORMAL").toUpperCase();
    const rawTitle = data.title || "Society Announcement";
    const prefix = priority === "URGENT"
      ? "[URGENT] "
      : priority === "IMPORTANT"
        ? "[Important] "
        : "";
    const body = truncateText(data.body || "", 180);

    await sendPushToTokens(
      tokens,
      {
        title: `${prefix}${rawTitle}`,
        body,
      },
      {
        type: "ANNOUNCEMENT",
        announcementId: event.params.announcementId,
        priority,
      }
    );
  }
);

/**
 * Sends a push notification to the assigned resident when a bill is created.
 */
exports.onBillCreated = onDocumentCreated(
  "bills/{billId}",
  async (event) => {
    const bill = event.data?.data();
    if (!bill) return;

    const tokens = await getResidentTokensForPlot(bill.residentUid, bill.plotId);
    if (tokens.length === 0) return;

    const utilityLabel = formatUtilityName(bill.utilityType);
    const amountLabel = formatAmountPkr(bill.amountPkr);
    const dueLabel = formatUtcDate(bill.dueDate);
    const monthLabel = bill.billingMonth ? ` (${bill.billingMonth})` : "";

    await sendPushToTokens(
      tokens,
      {
        title: `New ${utilityLabel} Bill`,
        body: `${amountLabel}${monthLabel} is due on ${dueLabel}.`,
      },
      {
        type: "BILL",
        billId: event.params.billId,
        plotId: bill.plotId || "",
      }
    );
  }
);

/**
 * Sends a push notification to the resident whenever a complaint's status changes.
 */
exports.onComplaintUpdated = onDocumentUpdated(
  "complaints/{complaintId}",
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!before || !after) return;

    if (before.status === after.status) {
      return;
    }

    const tokens = await getResidentTokensForPlot(after.residentUid, after.plotId);
    if (tokens.length === 0) return;

    const category = formatUtilityName(after.category);
    const reply = (after.adminRemarks || "").trim();
    const body = reply.length > 0
      ? truncateText(reply, 180)
      : `Your ${category} complaint is now ${after.status}.`;

    await sendPushToTokens(
      tokens,
      {
        title: `Complaint ${after.status}`,
        body,
      },
      {
        type: "COMPLAINT",
        complaintId: event.params.complaintId,
        status: after.status || "",
      }
    );
  }
);

/**
 * Daily scheduled job (09:00 PKT) sending FCM reminders 3 days before a bill's due date.
 */
exports.sendDueBillReminders = onSchedule(
  {
    schedule: "every day 09:00",
    timeZone: "Asia/Karachi",
  },
  async () => {
    const { startUtc, endUtc } = getTargetUtcWindowDaysAhead("Asia/Karachi", 3);

    const billsSnap = await db
      .collection(BILLS_COLLECTION)
      .where("status", "==", "UNPAID")
      .where("dueDate", ">=", startUtc)
      .where("dueDate", "<", endUtc)
      .get();

    if (billsSnap.empty) return;

    const tasks = billsSnap.docs.map(async (billDoc) => {
      const bill = billDoc.data();
      if (!bill || bill.reminder3DaySent === true) {
        return;
      }

      const tokens = await getResidentTokensForPlot(bill.residentUid, bill.plotId);
      if (tokens.length > 0) {
        const utilityLabel = formatUtilityName(bill.utilityType);
        const amountLabel = formatAmountPkr(bill.amountPkr);
        const dueLabel = formatUtcDate(bill.dueDate);

        await sendPushToTokens(
          tokens,
          {
            title: "Bill Due in 3 Days",
            body: `Reminder: Your ${utilityLabel} bill (${amountLabel}) is due on ${dueLabel}.`,
          },
          {
            type: "BILL_REMINDER",
            billId: billDoc.id,
            plotId: bill.plotId || "",
          }
        );
      }

      await billDoc.ref.update({
        reminder3DaySent: true,
        reminder3DaySentAt: Date.now(),
      });
    });

    await Promise.allSettled(tasks);
  }
);

async function getResidentTokensForPlot(residentUid, plotId) {
  const tokenSet = new Set();

  if (typeof residentUid === "string" && residentUid.trim().length > 0) {
    const userDoc = await db.collection(USERS_COLLECTION).doc(residentUid.trim()).get();
    const userData = userDoc.exists ? userDoc.data() : null;
    if (userData?.active === true && typeof userData.fcmToken === "string" && userData.fcmToken.trim()) {
      tokenSet.add(userData.fcmToken.trim());
    }
  }

  if (tokenSet.size === 0 && typeof plotId === "string" && plotId.trim().length > 0) {
    const plotUsersSnap = await db
      .collection(USERS_COLLECTION)
      .where("plotId", "==", plotId.trim())
      .where("active", "==", true)
      .get();

    plotUsersSnap.forEach((doc) => {
      const token = doc.data()?.fcmToken;
      if (typeof token === "string" && token.trim().length > 0) {
        tokenSet.add(token.trim());
      }
    });
  }

  return Array.from(tokenSet);
}

async function sendPushToTokens(tokens, notification, data) {
  const uniqueTokens = Array.from(
    new Set(tokens.filter((t) => typeof t === "string" && t.trim().length > 0))
  );
  if (uniqueTokens.length === 0) return;

  const invalidTokens = [];
  const chunkSize = 500;

  for (let i = 0; i < uniqueTokens.length; i += chunkSize) {
    const batchTokens = uniqueTokens.slice(i, i + chunkSize);
    const response = await admin.messaging().sendEachForMulticast({
      tokens: batchTokens,
      notification,
      data,
      android: {
        notification: {
          channelId: "kb_gardens_alerts",
        },
      },
    });

    response.responses.forEach((resp, idx) => {
      if (!resp.success) {
        const code = resp.error?.code;
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          invalidTokens.push(batchTokens[idx]);
        }
      }
    });
  }

  if (invalidTokens.length > 0) {
    await Promise.allSettled(
      invalidTokens.map(async (badToken) => {
        const staleSnap = await db
          .collection(USERS_COLLECTION)
          .where("fcmToken", "==", badToken)
          .get();
        return Promise.all(
          staleSnap.docs.map((doc) => doc.ref.update({ fcmToken: null }))
        );
      })
    );
  }
}

function getTargetUtcWindowDaysAhead(timeZone, daysAhead) {
  const isoDate = new Intl.DateTimeFormat("en-CA", { timeZone }).format(new Date());
  const [year, month, day] = isoDate.split("-").map(Number);
  const startUtc = Date.UTC(year, month - 1, day + daysAhead, 0, 0, 0, 0);
  return {
    startUtc,
    endUtc: startUtc + DAY_MS,
  };
}

function formatUtilityName(raw) {
  if (!raw || typeof raw !== "string") return "Utility";
  const lower = raw.toLowerCase();
  return lower.charAt(0).toUpperCase() + lower.slice(1);
}

function formatAmountPkr(amount) {
  const num = Number(amount);
  if (!Number.isFinite(num)) return "PKR 0";
  return `PKR ${num.toLocaleString("en-US")}`;
}

function formatUtcDate(millis) {
  const num = Number(millis);
  if (!Number.isFinite(num) || num <= 0) return "upcoming due date";
  return new Intl.DateTimeFormat("en-GB", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    timeZone: "UTC",
  }).format(new Date(num));
}

function truncateText(text, maxLength) {
  if (text.length <= maxLength) return text;
  return `${text.slice(0, maxLength - 3)}...`;
}
