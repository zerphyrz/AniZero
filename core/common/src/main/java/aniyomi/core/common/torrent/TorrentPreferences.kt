package aniyomi.core.common.torrent

import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum

class TorrentPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun torrServerEnable() = preferenceStore.getBoolean("pref_torrserver_enable", false)
    fun torrServerShownNotice() = preferenceStore.getBoolean("pref_torrserver_shownotice", false)

    fun torrServerPort() = preferenceStore.getString("pref_torrserver_port", "8090")
    fun torrServerTrackers() = preferenceStore.getString(
        "pref_torrserver_tackers",
        """http://nyaa.tracker.wf:7777/announce
           http://anidex.moe:6969/announce
           http://tracker.anirena.com:80/announce
           udp://tracker.opentrackr.org:1337/announce
           udp://open.stealth.si:80/announce
           udp://tracker.torrent.eu.org:451/announce
           udp://open.demonii.com:1337/announce
           udp://open.tracker.cl:1337/announce
           udp://exodus.desync.com:6969/announce
           udp://tracker.qu.ax:6969/announce
           udp://tracker-udp.gbitt.info:80/announce
           udp://tracker.theoks.net:6969/announce
           udp://tracker.corpscorp.online:80/announce
           udp://tracker.startwork.cv:1337/announce
           udp://tracker.bittor.pw:1337/announce
           udp://tracker2.dler.org:80/announce
           udp://tracker.dler.org:6969/announce
           http://tracker.dler.com:6969/announce
           udp://explodie.org:6969/announce
           udp://tracker.t-rb.org:6969/announce
           udp://tracker.ixuexi.click:6969/announce
           udp://tracker.edkj.club:6969/announce
           https://tracker.aburaya.live:443/announce""".replace(" ", ""),
    )

    /** The addresses in [torrServerTrackers], which may have been edited by hand. */
    fun trackers(): List<String> = torrServerTrackers().get()
        .split('\n', ',')
        .map { it.trim() }
        .filter { it.substringBefore("://", "") in setOf("http", "https", "udp") }
        .distinct()

    fun torrServerProxyMode() = preferenceStore.getEnum("pref_torrserver_proxymode", ProxyMode.None)
    fun torrServerProxyUrl() = preferenceStore.getString("pref_torrserver_proxyurl", "")
}

enum class ProxyMode(val value: String) {
    None("tracker"),
    Tracker("tracker"),
    Peers("peers"),
    Full("full"),
}
