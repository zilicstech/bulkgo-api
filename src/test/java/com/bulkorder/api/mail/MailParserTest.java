package com.bulkorder.api.mail;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MailParserTest {
    @Test
    void readsASixDigitCodeAndIgnoresOrdinaryMail() {
        assertEquals("482193", MailParser.otp("Your Flipkart code", "482193 is your verification code").orElseThrow());
        assertTrue(MailParser.otp("Shipped", "Your package is on the way").isEmpty());
    }

    @Test
    void readsTheOrderJourneyFromTheSubject() {
        var hit = MailParser.tracking("Order confirmed OD1234567890", "Thanks for your order").orElseThrow();
        assertEquals("CONFIRMED", hit.type());
        assertEquals("OD1234567890", hit.externalOrderId());
        assertEquals("DELIVERED", MailParser.tracking("Delivered", "OD1234567890 was delivered").orElseThrow().type());
    }

    @Test
    void readsTheDeliveryCodeForAnOrderThatIsOutForDelivery() {
        var hit = MailParser.tracking(
                "Out for delivery",
                "Order OD3394188333230041 is out for delivery. Delivery OTP is 482193.").orElseThrow();
        assertEquals("OUT_FOR_DELIVERY", hit.type());
        assertEquals("OD3394188333230041", hit.externalOrderId());
        assertEquals("482193", hit.deliveryCode());
    }

    @Test
    void usesThePlusTagAsTheAccountAlias() {
        assertEquals("desk42", MailParser.alias("orders+desk42@retail.example"));
    }

    @Test
    void matchesACodeSentToTheAccountAddressItself() {
        assertEquals(
                java.util.List.of("buyer@gmail.com", "buyer"),
                MailParser.recipientKeys("buyer@gmail.com"));
        assertEquals(
                java.util.List.of("orders+desk42@retail.example", "desk42", "orders+desk42"),
                MailParser.recipientKeys("  Orders+desk42@retail.example "));
    }
}
