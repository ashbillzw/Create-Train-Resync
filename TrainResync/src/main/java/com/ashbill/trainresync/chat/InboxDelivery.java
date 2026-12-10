package com.ashbill.trainresync.chat;

import java.util.UUID;

import cat.jiu.core.util.element.Text;
import cat.jiu.email.EmailAPI;
import cat.jiu.email.element.Email;
import cat.jiu.email.element.EmailSenderGroup;

final class InboxDelivery {
    static boolean send(UUID target, PlayerNotice notice) {
        Email email = new Email(new Text(notice.title()), new Text(notice.sender()))
                .addMessage(notice.body()).setCreateTimeToNow();
        return EmailAPI.sendEmail(EmailSenderGroup.SYSTEM, target.toString(), email);
    }
}
