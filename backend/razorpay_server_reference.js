/**
 * FRIEND SOCIAL — Server-Side Razorpay Order Creation, Signature Verification & Webhook Reference
 *
 * Deploy as Firebase Cloud Functions (Node.js 20+) or any trusted Express backend.
 * REQUIRED SERVER ENVIRONMENT VARIABLES (NEVER embed in Android client!):
 *   RAZORPAY_KEY_ID=rzp_live_...
 *   RAZORPAY_KEY_SECRET=...
 *   RAZORPAY_WEBHOOK_SECRET=...
 *   FIRESTORE_DATABASE_ID=ai-studio-android-3f5245f1-a7ba-4f70-9956-2a33a085b2a6
 */

const crypto = require("crypto");
const express = require("express");
const Razorpay = require("razorpay");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

admin.initializeApp();
const db = getFirestore(process.env.FIRESTORE_DATABASE_ID);

const razorpay = new Razorpay({
  key_id: process.env.RAZORPAY_KEY_ID,
  key_secret: process.env.RAZORPAY_KEY_SECRET,
});

const app = express();

// 1. Create Razorpay Order (verifies Firebase Auth ID token & authoritative package price from DB)
app.post("/api/razorpay/create-order", express.json(), async (req, res) => {
  try {
    const authHeader = req.headers.authorization || "";
    const idToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7) : null;
    if (!idToken) return res.status(401).json({ error: "Missing auth token" });
    const decoded = await admin.auth().verifyIdToken(idToken);

    const { campaignId } = req.body;
    const campRef = db.collection("sponsorship_campaigns").doc(campaignId);
    const campSnap = await campRef.get();
    if (!campSnap.exists) return res.status(404).json({ error: "Campaign not found" });
    const camp = campSnap.data();
    if (camp.ownerId !== decoded.uid) return res.status(403).json({ error: "Forbidden" });

    // Always read price from authoritative package document, never trust client amount
    const pkgSnap = await db.collection("sponsorship_packages").doc(camp.packageId).get();
    if (!pkgSnap.exists || !pkgSnap.data().available) {
      return res.status(400).json({ error: "Package unavailable" });
    }
    const amountInr = pkgSnap.data().priceInr;
    const order = await razorpay.orders.create({
      amount: amountInr * 100, // paise
      currency: "INR",
      receipt: campaignId,
      notes: { campaignId, userId: decoded.uid },
    });

    await campRef.update({ razorpayOrderId: order.id, updatedAt: FieldValue.serverTimestamp() });
    res.json({ orderId: order.id, amount: order.amount, currency: order.currency, keyId: process.env.RAZORPAY_KEY_ID });
  } catch (err) {
    console.error("create-order failed", err);
    res.status(500).json({ error: "Unable to create payment order" });
  }
});

// 2. Verify Payment Signature & Atomically Activate Campaign
app.post("/api/razorpay/verify-payment", express.json(), async (req, res) => {
  try {
    const { campaignId, paymentId, razorpay_order_id, razorpay_payment_id, razorpay_signature } = req.body;
    const expected = crypto
      .createHmac("sha256", process.env.RAZORPAY_KEY_SECRET)
      .update(`${razorpay_order_id}|${razorpay_payment_id}`)
      .digest("hex");

    const sigOk =
      expected.length === (razorpay_signature || "").length &&
      crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(razorpay_signature || ""));
    if (!sigOk) return res.status(400).json({ error: "Invalid payment signature" });

    await db.runTransaction(async (tx) => {
      const campRef = db.collection("sponsorship_campaigns").doc(campaignId);
      const payRef = db.collection("payments").doc(paymentId);
      const campSnap = await tx.get(campRef);
      if (!campSnap.exists) throw new Error("Campaign missing");
      if (campSnap.data().paymentStatus === "verified") return; // idempotent duplicate guard

      tx.update(payRef, {
        status: "verified",
        razorpayOrderId: razorpay_order_id,
        razorpayPaymentId: razorpay_payment_id,
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.update(campRef, {
        status: "active",
        paymentStatus: "verified",
        razorpayOrderId: razorpay_order_id,
        updatedAt: FieldValue.serverTimestamp(),
      });
    });

    res.json({ ok: true, status: "active" });
  } catch (err) {
    console.error("verify-payment failed", err);
    res.status(500).json({ error: "Verification failed" });
  }
});

// 3. Razorpay Webhook Verification (raw body HMAC)
app.post("/api/razorpay/webhook", express.raw({ type: "application/json" }), async (req, res) => {
  const sig = req.headers["x-razorpay-signature"] || "";
  const expected = crypto
    .createHmac("sha256", process.env.RAZORPAY_WEBHOOK_SECRET)
    .update(req.body)
    .digest("hex");
  if (sig.length !== expected.length || !crypto.timingSafeEqual(Buffer.from(sig), Buffer.from(expected))) {
    return res.status(400).send("Invalid webhook signature");
  }
  const event = JSON.parse(req.body.toString("utf8"));
  if (event.event === "payment.captured") {
    const entity = event.payload.payment.entity;
    const campaignId = entity.notes && entity.notes.campaignId;
    if (campaignId) {
      await db.collection("sponsorship_campaigns").doc(campaignId).update({
        status: "active",
        paymentStatus: "verified",
        razorpayOrderId: entity.order_id,
        updatedAt: FieldValue.serverTimestamp(),
      });
    }
  }
  res.json({ received: true });
});

module.exports = app;
