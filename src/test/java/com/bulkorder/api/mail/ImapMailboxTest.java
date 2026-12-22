package com.bulkorder.api.mail;

import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Folder;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImapMailboxTest {
    @Test
    void readsACodeFromALocalImapServer() throws Exception {
        GreenMail mail = new GreenMail(ServerSetupTest.IMAP);
        GreenMailUser user = mail.setUser("orders@retail.test", "secret");
        mail.start();
        try {
            MimeMessage message = new MimeMessage((Session) null);
            message.setRecipients(MimeMessage.RecipientType.TO, "orders+desk42@retail.test");
            message.setSubject("Your Flipkart verification code");
            message.setText("482193 is your code");
            user.deliver(message);

            Properties properties = new Properties();
            properties.put("mail.store.protocol", "imap");
            Session session = Session.getInstance(properties);
            Store store = session.getStore("imap");
            store.connect("127.0.0.1", mail.getImap().getPort(), "orders@retail.test", "secret");
            Folder folder = store.getFolder("INBOX");
            folder.open(Folder.READ_ONLY);
            String subject = folder.getMessage(1).getSubject();
            String body = folder.getMessage(1).getContent().toString();
            assertEquals("482193", MailParser.otp(subject, body).orElseThrow());
            assertEquals("desk42", MailParser.alias("orders+desk42@retail.test"));
            folder.close(false);
            store.close();
        } finally {
            mail.stop();
        }
    }
}
