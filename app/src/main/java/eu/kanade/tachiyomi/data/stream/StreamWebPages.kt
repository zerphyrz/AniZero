package eu.kanade.tachiyomi.data.stream

/** What browsers show, so a TV or computer without the app can watch as well. */
object StreamWebPages {

    class Texts(
        val enterPin: String,
        val open: String,
        val wrongPin: String,
        val locked: String,
        val empty: String,
        val playlist: String,
        val playerHint: String,
        val back: String,
    )

    fun pin(device: String, texts: Texts, error: String? = null) = page(
        device,
        """
        <form class="pin" method="post" action="/pin">
        <h1>${device.escape()}</h1>
        <label for="pin">${texts.enterPin.escape()}</label>
        <input id="pin" name="pin" inputmode="numeric" autocomplete="off" maxlength="4" autofocus required>
        ${error?.let { "<p class=\"error\" role=\"alert\">${it.escape()}</p>" }.orEmpty()}
        <button>${texts.open.escape()}</button>
        </form>
        """,
    )

    fun list(device: String, animes: List<StreamAnimeItem>, texts: Texts) = page(
        device,
        buildString {
            append("<h1>${device.escape()}</h1>")
            if (animes.isEmpty()) append("<p>${texts.empty.escape()}</p>")
            append("<div class=\"grid\">")
            animes.forEach {
                append(
                    "<a href=\"/anime/${it.id}\"><img loading=\"lazy\" alt=\"\" src=\"/cover/${it.id}?v=${it.modified}\">",
                )
                append("<span>${it.title.escape()}</span></a>")
            }
            append("</div>")
        },
    )

    fun anime(details: StreamAnimeDetails, token: String, texts: Texts) = page(
        details.anime.title,
        buildString {
            append("<p><a href=\"/\">← ${texts.back.escape()}</a></p>")
            append("<h1>${details.anime.title.escape()}</h1>")
            details.anime.description?.let { append("<p class=\"description\">${it.escape()}</p>") }
            append("<video id=\"player\" controls hidden></video>")
            append("<p class=\"hint\">${texts.playerHint.escape()} ")
            append("<a href=\"/playlist.m3u?anime=${details.anime.id}\">${texts.playlist.escape()}</a></p><ul>")
            details.episodes.forEach {
                // The link has the token, so it also works when it's copied to a player
                val url = "${StreamServer.videoPath(details.anime.id, it)}?t=$token"
                append("<li><a class=\"episode\" href=\"${url.escape()}\">${it.name.escape()}</a></li>")
            }
            append("</ul>")
            append(
                """
                <script>
                const player = document.getElementById('player');
                document.querySelectorAll('.episode').forEach(link => link.addEventListener('click', event => {
                    event.preventDefault();
                    document.querySelectorAll('.playing').forEach(it => it.classList.remove('playing'));
                    link.classList.add('playing');
                    player.hidden = false;
                    player.src = link.href;
                    player.play().catch(() => {});
                    player.scrollIntoView({behavior: 'smooth'});
                }));
                </script>
                """.trimIndent(),
            )
        },
    )

    private fun page(title: String, body: String) =
        """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1"><title>${title.escape()}</title><style>
        :root { color-scheme: dark; }
        body { background: #101014; color: #ececf1; font: 16px/1.5 system-ui, sans-serif; margin: 0 auto;
            max-width: 1100px; padding: 20px; }
        a { color: inherit; } h1 { font-size: 1.5rem; line-height: 1.25; overflow-wrap: anywhere; }
        .grid { display: grid; gap: 20px 14px; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); }
        .grid a { text-decoration: none; overflow-wrap: anywhere; }
        .grid img { aspect-ratio: 2/3; background: #24242c; border-radius: 8px; display: block; margin-bottom: 6px;
            object-fit: cover; width: 100%; }
        video { background: #000; max-height: 80vh; width: 100%; } .hint, .description { color: #a9a9b8; }
        ul { list-style: none; padding: 0; } li a { border-radius: 8px; display: block; padding: 12px;
            overflow-wrap: anywhere; text-decoration: none; }
        li a:hover, li a:focus-visible, .playing { background: #24242c; }
        .pin { display: grid; gap: 14px; margin: 15vh auto; max-width: 280px; }
        .pin input { font-size: 2rem; letter-spacing: .4em; text-align: center; width: 100%; box-sizing: border-box; }
        .pin button { background: #7c5cff; border: 0; border-radius: 8px; color: #fff; font: inherit; padding: 12px; }
        .error { color: #ff8a8a; margin: 0; }
        </style></head><body>$body</body></html>
        """.trimIndent()

    private fun String.escape() = replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
