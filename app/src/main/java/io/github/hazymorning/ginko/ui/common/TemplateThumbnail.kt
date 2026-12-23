package io.github.hazymorning.ginko.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.graph
import io.github.hazymorning.ginko.render.TemplatePreview
import io.github.hazymorning.ginko.render.WidgetSize
import io.github.hazymorning.ginko.template.TemplateInfo

@Composable
fun rememberTemplatePreview(
    template: TemplateInfo,
    size: WidgetSize,
    span: Pair<Int, Int>? = null,
): State<TemplatePreview?> {
    val previews = LocalContext.current.graph.previews
    val dark = isSystemInDarkTheme()
    val keys = arrayOf(template.id, template.updatedAt, template.permissions, size, dark, span)
    return produceState<TemplatePreview?>(null, *keys) {
        value = previews.preview(template.id, size, dark, span)
    }
}

@Composable
fun TemplateThumbnail(preview: TemplatePreview?, size: WidgetSize, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(size.widthDp / size.heightDp), contentAlignment = Alignment.Center) {
        when (preview) {
            null -> DelayedLoader()

            is TemplatePreview.Image -> Image(
                preview.bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )

            TemplatePreview.NeedsHomeAssistant -> WindowNotice(
                R.drawable.ic_info,
                stringResource(R.string.needs_home_assistant),
            )

            TemplatePreview.NeedsPermission -> WindowNotice(
                R.drawable.ic_info,
                stringResource(R.string.thumbnail_needs_permission),
            )

            is TemplatePreview.Failed -> WindowNotice(
                R.drawable.ic_error_circle,
                stringResource(R.string.thumbnail_failed),
            )
        }
    }
}

@Composable
fun WindowNotice(icon: Int, text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
