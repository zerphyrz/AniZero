package eu.kanade.presentation.more

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.CustomAppIcon
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
fun LogoHeader() {
    val context = LocalContext.current
    val customIconVersion by remember { Injekt.get<UiPreferences>().customAppIconVersion() }.collectAsState()
    val customIcon by produceState<ImageBitmap?>(initialValue = null, customIconVersion) {
        value = if (customIconVersion != 0L) {
            withIOContext { CustomAppIcon(context).load()?.asImageBitmap() }
        } else {
            null
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val image = customIcon
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier
                    .padding(vertical = 48.dp)
                    .size(80.dp)
                    .clip(MaterialTheme.shapes.large),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_ani),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(vertical = 56.dp)
                    .size(64.dp),
            )
        }

        HorizontalDivider()
    }
}
