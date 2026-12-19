package eu.lelaps.core.data.settings

/**
 * Phase 31: the settings part of the diagnostic report. Only on/off, choices and counts, by an explicit list: never
 * names, numbers, sites, list or server addresses, Wi-Fi names or app names. A new setting is left out until it is
 * added here on purpose.
 */
object DiagnosticSettings {
    fun lines(
        s: AppSettings,
        now: Long,
    ): List<String> {
        val r = s.responses
        val calls = s.repeatCalls
        return listOf(
            "country: " + (s.countryOverride?.let { "$it (chosen)" } ?: "from the phone"),
            "app language: " + (s.language ?: "phone language"),
            "first setup finished: ${yes(s.onboardingDone)}",
            "website protection: ${on(s.webProtection)}",
            "trackers blocked: ${yes(s.blockTrackers)}",
            "DNS server: " + if (s.dnsServer == DnsServer.QUAD9) "Quad9 (default)" else "other (${s.dnsServer.kind})",
            "extra lists: ${s.customLists.size}, on: ${s.customLists.count { it.enabled }}",
            "own blocked sites: ${s.ownBlockedDomains.size}, own allowed sites: ${s.ownAllowedDomains.size}",
            "apps without internet: ${s.appsWithoutInternet.size}, apps with trackers allowed: ${s.appsTrackersAllowed.size}",
            "trusted apps: ${s.trustedApps.size}",
            "paused: ${yes(s.pausedUntil > now)}, paused on one Wi-Fi: ${yes(s.pausedNetwork != null)}",
            "warn-only trial: ${yes(s.trialMode)}",
            "short-link check: ${on(s.expandShortLinks)}, AI text check: ${on(s.aiTextCheck)}",
            "Wi-Fi warning: ${on(s.wifiWarning)}, SIM change alert: ${on(s.simSwapAlert)}, " +
                "bank-call warning: ${on(s.bankCallWarning)}, weekly score: ${on(s.weeklyScore)}",
            "responses: scam call ${r.knownScamCall}, suspicious call ${r.suspiciousCall}, unwanted call " +
                "${r.unwantedCall}, dangerous link ${r.dangerousLink}, risky message ${r.riskyMessage}, risky app ${r.riskyApp}",
            "Someone needs me: ${calls.who}, ${calls.window()} min, ${calls.people.size} people, " +
                "${calls.skip.size} turned off",
            "stopped sites now: ${s.heldNow(now).size}, banner reminders now: ${warnings(s, now)}",
        )
    }

    private fun warnings(
        s: AppSettings,
        now: Long,
    ) = s.openWarnings.count { it.until > now }

    private fun on(b: Boolean) = if (b) "on" else "off"

    private fun yes(b: Boolean) = if (b) "yes" else "no"
}
