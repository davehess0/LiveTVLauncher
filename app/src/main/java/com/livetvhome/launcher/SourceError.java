package com.livetvhome.launcher;

/**
 * A source (tuner, DVR, IPTV playlist, Plex, Jellyfin...) answered, but not usefully: an HTTP
 * error, a sign-in problem, or a device that isn't what the address was set up for. That's a setup
 * or server problem for the user to sort out, not a bug in the app, so it's logged as a warning
 * rather than reported as an error (see {@link AppLog#problem}).
 */
class SourceError extends Exception {
    /** The HTTP status the source answered with, or 0 when it isn't about one. */
    final int httpCode;

    SourceError(String message) { this(message, 0); }

    SourceError(String message, int httpCode) {
        super(message);
        this.httpCode = httpCode;
    }
}
