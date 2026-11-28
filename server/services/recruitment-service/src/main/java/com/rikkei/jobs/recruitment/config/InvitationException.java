package com.rikkei.jobs.recruitment.config;

import com.rikkei.jobs.recruitment.exception.InviteErrorCode;
import lombok.Getter;

/** DN-03: không gửi được lời mời. Luôn trả 409 kèm đúng mã của InviteErrorCode. */
@Getter
public class InvitationException extends RuntimeException {
    private final InviteErrorCode code;

    public InvitationException(InviteErrorCode code) {
        super(code.message());
        this.code = code;
    }
}
