package com.eventalpha.auth;

import java.io.IOException;

public interface MailSender {
    void send(String recipient, String subject, String body) throws IOException;
}
