package com.omcryfio.mail;

public record EmailMessage(
        String to,
        String subject,
        String html,
        String text
) {
}
