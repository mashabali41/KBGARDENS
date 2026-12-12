package com.kbgardens;

import com.kbgardens.data.model.Announcement;
import com.kbgardens.data.model.Bill;
import com.kbgardens.data.model.Complaint;
import com.kbgardens.data.model.Listing;
import com.kbgardens.data.model.ListingInquiry;
import com.kbgardens.data.model.Payment;
import com.kbgardens.data.model.PaymentAccountSettings;
import com.kbgardens.data.model.Plot;
import com.kbgardens.data.model.User;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * Verifies that all Firestore Java models expose public empty constructors
 * and getters/setters properly.
 */
public class ModelTest {

    @Test
    public void allFirestoreModelsHaveEmptyConstructors() {
        User user = new User();
        user.setRole(User.ROLE_RESIDENT);
        assertEquals(User.ROLE_RESIDENT, user.getRole());

        Plot plot = new Plot();
        plot.setStreet("St#1");
        assertEquals("St#1", plot.getStreet());

        Bill bill = new Bill();
        bill.setUtilityType(Bill.TYPE_WATER);
        bill.setStatus(Bill.STATUS_UNPAID);
        assertEquals(Bill.TYPE_WATER, bill.getUtilityType());
        assertEquals(Bill.STATUS_UNPAID, bill.getStatus());

        Payment payment = new Payment();
        payment.setMethod(Payment.METHOD_MOBILE_WALLET);
        payment.setReceiptNumber("KBG-20261212-ABC123");
        assertEquals(Payment.METHOD_MOBILE_WALLET, payment.getMethod());
        assertEquals("KBG-20261212-ABC123", payment.getReceiptNumber());

        PaymentAccountSettings settings = new PaymentAccountSettings();
        settings.setBankName("Meezan Bank");
        assertEquals("Meezan Bank", settings.getBankName());

        Complaint complaint = new Complaint();
        complaint.setUrgency(Complaint.URGENCY_URGENT);
        complaint.setAiSuggestedCategory(Complaint.CATEGORY_GAS);
        complaint.setAiSuggestedUrgency(Complaint.URGENCY_URGENT);
        complaint.setAiTriageReason("Gas leak detected");
        assertEquals(Complaint.URGENCY_URGENT, complaint.getUrgency());
        assertEquals(Complaint.CATEGORY_GAS, complaint.getAiSuggestedCategory());

        assertNotNull(new Announcement());

        Listing listing = new Listing();
        listing.setPropertyType(Listing.TYPE_COMMERCIAL);
        listing.setStatus(Listing.STATUS_AVAILABLE);
        listing.setInstallmentTerms("25% down, 24 monthly installments");
        assertEquals(Listing.TYPE_COMMERCIAL, listing.getPropertyType());
        assertEquals(Listing.STATUS_AVAILABLE, listing.getStatus());

        ListingInquiry inquiry = new ListingInquiry();
        inquiry.setStatus(ListingInquiry.STATUS_NEW);
        assertEquals(ListingInquiry.STATUS_NEW, inquiry.getStatus());
    }
}
