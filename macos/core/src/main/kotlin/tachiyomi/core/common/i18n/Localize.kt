package tachiyomi.core.common.i18n

import android.content.Context
import dev.icerock.moko.resources.PluralsResource
import dev.icerock.moko.resources.StringResource
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Looking a text up is not cheap here, and the same ones are drawn again and again. */
private val texts = ConcurrentHashMap<Pair<StringResource, Locale>, String>()

@Suppress("UnusedReceiverParameter")
fun Context.stringResource(resource: StringResource): String {
    val locale = Locale.getDefault()
    return texts.getOrPut(resource to locale) { resource.localized(locale).fixed() }
}

fun Context.stringResource(resource: StringResource, vararg args: Any): String =
    stringResource(resource).format(Locale.getDefault(), args)

@Suppress("UnusedReceiverParameter")
fun Context.pluralStringResource(resource: PluralsResource, count: Int): String =
    resource.localized(Locale.getDefault(), count).fixed()

fun Context.pluralStringResource(resource: PluralsResource, count: Int, vararg args: Any): String =
    pluralStringResource(resource, count).format(Locale.getDefault(), args)

private fun String.format(locale: Locale, args: Array<out Any>) = String.format(locale, this, *args)

// TODO: janky workaround for https://github.com/icerockdev/moko-resources/issues/337
private fun String.fixed() =
    this.replace("""\""", """"""")
