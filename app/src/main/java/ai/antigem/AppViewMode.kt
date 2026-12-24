package ai.antigem

/**
 * Top-level window pane destinations.
 *
 * Persisted state and deep links MUST serialize [name] strings only — never [ordinal].
 * Desktop permanently excludes [BROWSER] (external browser extension only).
 */
enum class AppViewMode {
    CHAT,
    IDE,
    TERMINAL,
    BROWSER,
    NOTES,
    FILES,
    /** The Run screen: a folder's commands and their live output (runs keep going on other screens) */
    RUN,
    /** Private Space: passwords, API keys, 2FA and private notes, encrypted; composed only while shown */
    PRIVATE_SPACE,
    /** The Network Interceptor: capture apps' traffic, inspect, edit and resend (kept once opened, like Run) */
    NETWORK,
    /** Teams: AI members and their chats (docs/teams), kept once opened */
    TEAMS,
}
