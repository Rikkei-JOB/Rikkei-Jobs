package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.entity.JobInvitation;
import java.util.UUID;

public interface InvitationMailSender {
    void send(UUID notificationId, String email, JobInvitation invitation);
}
