package eu.kanade.tachiyomi.ui.download.anime

import android.view.View
import androidx.recyclerview.widget.ItemTouchHelper
import eu.davidea.viewholders.FlexibleViewHolder
import eu.kanade.domain.custominfo.displayName
import eu.kanade.domain.custominfo.displayTitle
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.anime.model.AnimeDownload
import eu.kanade.tachiyomi.data.download.anime.transferDetails
import eu.kanade.tachiyomi.databinding.DownloadItemBinding
import eu.kanade.tachiyomi.util.view.popupMenu
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR

/**
 * Class used to hold the data of a download.
 * All the elements from the layout file "download_item" are available in this class.
 *
 * @param view the inflated view for this holder.
 * @constructor creates a new download holder.
 */
class AnimeDownloadHolder(private val view: View, val adapter: AnimeDownloadAdapter) :
    FlexibleViewHolder(view, adapter) {

    private val binding = DownloadItemBinding.bind(view)

    init {
        setDragHandleView(binding.reorder)
        binding.menu.setOnClickListener { it.post { showPopupMenu(it) } }
    }

    private lateinit var download: AnimeDownload

    /**
     * Binds this holder with the given category.
     *
     * @param download the download to bind.
     */
    fun bind(download: AnimeDownload) {
        this.download = download
        notifyError()

        // Update the manga title
        binding.mangaFullTitle.text = download.anime.displayTitle

        // Update the progress bar and the number of downloaded pages
        val video = download.video
        if (video == null) {
            binding.downloadProgress.progress = 0
            binding.downloadProgress.max = 1
            binding.downloadProgressText.text = ""
        } else {
            binding.downloadProgress.max = 100
            notifyProgress()
            notifyDownloadedPages()
        }
    }

    /** Shows why the download failed in place of the name of the episode, which needs the space. */
    fun notifyError() {
        binding.chapterTitle.text = download.error ?: download.episode.displayName
    }

    /**
     * Updates the progress bar of the download.
     */
    fun notifyProgress() {
        notifyError()
        if (binding.downloadProgress.max == 1) {
            binding.downloadProgress.max = 100
        }
        if (download.progress == 0) {
            binding.downloadProgress.isIndeterminate = true
        } else {
            binding.downloadProgress.isIndeterminate = false
            binding.downloadProgress.setProgressCompat(download.progress, true)
        }
    }

    /**
     * Updates the text field of the number of downloaded pages.
     */
    fun notifyDownloadedPages() {
        val context = view.context
        val details = download.transferDetails(context)
        binding.downloadProgressText.text = when {
            download.error != null -> context.stringResource(AYMR.strings.download_error)
            download.progress > 0 -> {
                val progress = context.stringResource(AYMR.strings.episode_download_progress, download.progress)
                // Only the first, the speed, to leave space for the title
                listOfNotNull(progress, details.firstOrNull()).joinToString(" • ")
            }
            details.isNotEmpty() -> details.first()
            download.isTorrent -> context.stringResource(AYMR.strings.torrent_finding_peers)
            else -> context.stringResource(MR.strings.update_check_notification_download_in_progress)
        }
    }

    override fun onItemReleased(position: Int) {
        super.onItemReleased(position)
        adapter.downloadItemListener.onItemReleased(position)
        binding.container.isDragged = false
    }

    override fun onActionStateChanged(position: Int, actionState: Int) {
        super.onActionStateChanged(position, actionState)
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
            binding.container.isDragged = true
        }
    }

    private fun showPopupMenu(view: View) {
        view.popupMenu(
            menuRes = R.menu.download_single,
            initMenu = {
                findItem(R.id.move_to_top).isVisible = bindingAdapterPosition > 1
                findItem(R.id.move_to_bottom).isVisible =
                    bindingAdapterPosition != adapter.itemCount - 1
            },
            onMenuItemClick = {
                adapter.downloadItemListener.onMenuItemClick(bindingAdapterPosition, this)
            },
        )
    }
}
