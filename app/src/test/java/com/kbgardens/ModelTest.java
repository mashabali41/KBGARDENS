package com.kbgardens;

import com.kbgardens.data.model.Announcement;
import com.kbgardens.data.model.Bill;
import com.kbgardens.data.model.Complaint;
import com.kbgardens.data.model.Listing;
import com.kbgardens.data.model.Payment;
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

        assertNotNull(new Payment());
        assertNotNull(new Complaint());
        assertNotNull(new Announcement());
        assertNotNull(new Listing());
    }
}
