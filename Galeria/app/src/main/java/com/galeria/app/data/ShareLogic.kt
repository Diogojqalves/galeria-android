package com.galeria.app.data

import java.text.Collator

/** Packages shown first in the share sheet, in this order, when installed. */
val PINNED_SHARE_PACKAGES: List<String> = listOf(
    "com.google.android.gm", // Gmail
    "com.microsoft.office.outlook", // Outlook
    "com.whatsapp", // WhatsApp
    "com.whatsapp.w4b", // WhatsApp Business
    "com.Slack", // Slack
)

/**
 * Orders share targets: Gmail, Outlook, other e-mail apps ([emailPackages], from a mailto: query),
 * WhatsApp (+ Business), Slack, then everything else alphabetically by label (pt-PT collation).
 * Within a package, the original order of its activities is kept.
 */
fun <T> orderShareTargets(
    targets: List<T>,
    packageOf: (T) -> String,
    labelOf: (T) -> String,
    emailPackages: Set<String>,
): List<T> {
    val collator = Collator.getInstance(PT_LOCALE).apply { strength = Collator.PRIMARY }
    fun rank(t: T): Int {
        val pkg = packageOf(t)
        return when (pkg) {
            PINNED_SHARE_PACKAGES[0] -> 0
            PINNED_SHARE_PACKAGES[1] -> 1
            PINNED_SHARE_PACKAGES[2] -> 3
            PINNED_SHARE_PACKAGES[3] -> 4
            PINNED_SHARE_PACKAGES[4] -> 5
            in emailPackages -> 2
            else -> 6
        }
    }
    return targets.withIndex()
        .sortedWith(
            Comparator { a, b ->
                val r = rank(a.value).compareTo(rank(b.value))
                when {
                    r != 0 -> r
                    rank(a.value) < 6 && packageOf(a.value) == packageOf(b.value) -> a.index.compareTo(b.index)
                    rank(a.value) < 6 -> packageOf(a.value).compareTo(packageOf(b.value))
                    else -> collator.compare(labelOf(a.value), labelOf(b.value)).let { if (it != 0) it else a.index.compareTo(b.index) }
                }
            },
        )
        .map { it.value }
}

/** Number of leading targets that are "pinned" (shown as suggestions). */
fun <T> pinnedCount(ordered: List<T>, packageOf: (T) -> String, emailPackages: Set<String>): Int =
    ordered.takeWhile { packageOf(it) in PINNED_SHARE_PACKAGES || packageOf(it) in emailPackages }.size
