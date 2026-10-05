package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.AnswerLink;

public record ChatLinkResponse(long id, String title, String url) {
    static ChatLinkResponse from(AnswerLink link) {
        return new ChatLinkResponse(link.id(), link.title(), link.url());
    }
}
