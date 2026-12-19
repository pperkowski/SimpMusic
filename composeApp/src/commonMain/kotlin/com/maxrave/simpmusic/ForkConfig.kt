package com.maxrave.simpmusic

/** Switches this fork sets differently from upstream SimpMusic. */
object ForkConfig {
    /**
     * Launch prompts: the notification permission request, the log-in warning, the lyrics-sharing,
     * review, blog and GitHub-star prompts, the remote promo banners and the update dialog (which would
     * offer upstream's releases). Off, so a fresh install opens straight to Home. Settings still offers
     * the manual update check.
     */
    const val LAUNCH_PROMPTS = false
}
