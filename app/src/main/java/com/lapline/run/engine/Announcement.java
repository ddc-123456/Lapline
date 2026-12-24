package com.lapline.run.engine;

public final class Announcement {
    public final AnnouncementKind kind;
    public final String text;

    public Announcement(AnnouncementKind kind, String text) {
        this.kind = kind;
        this.text = text;
    }
}
