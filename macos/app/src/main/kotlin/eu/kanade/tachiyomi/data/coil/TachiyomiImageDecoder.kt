package eu.kanade.tachiyomi.data.coil

import app.anizero.mac.MacImages
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import okio.BufferedSource
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.SamplingMode
import tachiyomi.core.common.util.system.ImageUtil
import kotlin.math.roundToInt

/** Decodes the kinds of images Skia can't, macOS can. */
class TachiyomiImageDecoder(private val source: ImageSource, private val options: Options) : Decoder {

    override suspend fun decode(): DecodeResult = MacImages.image(source.source().readByteArray()).use { image ->
        val scale = DecodeUtils.computeSizeMultiplier(
            srcWidth = image.width,
            srcHeight = image.height,
            dstWidth = options.size.widthPx(options.scale) { image.width },
            dstHeight = options.size.heightPx(options.scale) { image.height },
            scale = options.scale,
        ).coerceAtMost(1.0)
        val bitmap = Bitmap()
        bitmap.allocPixels(
            ImageInfo.makeN32Premul(
                (image.width * scale).roundToInt().coerceAtLeast(1),
                (image.height * scale).roundToInt().coerceAtLeast(1),
            ),
        )
        image.scalePixels(bitmap.peekPixels()!!, SamplingMode.MITCHELL, false)
        DecodeResult(image = bitmap.setImmutable().asImage(), isSampled = scale < 1)
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
            if (isApplicable(result.source.source())) TachiyomiImageDecoder(result.source, options) else null

        private fun isApplicable(source: BufferedSource): Boolean {
            val type = source.peek().inputStream().use(ImageUtil::findImageType)
            return type in listOf(ImageUtil.ImageType.AVIF, ImageUtil.ImageType.JXL, ImageUtil.ImageType.HEIF)
        }
    }
}
