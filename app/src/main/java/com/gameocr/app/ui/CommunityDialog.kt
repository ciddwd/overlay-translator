package com.gameocr.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gameocr.app.R
import com.gameocr.app.ui.theme.Slate100

@Composable
internal fun CommunityDialog(onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).width(354.dp),
            shape = RoundedCornerShape(23.dp),
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 20.dp)) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.settings_about_qq_group_label),
                        modifier = Modifier.padding(horizontal = 48.dp),
                        style = MaterialTheme.typography.titleLarge,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.common_close),
                            modifier = Modifier.size(28.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                                .padding(5.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp)
                        .height(IntrinsicSize.Min),
                ) {
                    listOf(QQ_GROUP_NUMBER to QQ_GROUP_URL, QQ_GROUP_2_NUMBER to QQ_GROUP_2_URL)
                        .forEachIndexed { index, (number, url) ->
                            CommunityLink(
                                icon = R.drawable.ic_community_qq,
                                label = stringResource(R.string.settings_about_qq_group_name_format, (index + 1).toString()),
                                number = number,
                                onClick = { onOpen(url) },
                            )
                        }
                    CommunityLink(
                        icon = R.drawable.ic_community_telegram,
                        label = stringResource(R.string.settings_about_telegram_group),
                        onClick = { onOpen(TELEGRAM_GROUP_URL) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.CommunityLink(
    @DrawableRes icon: Int,
    label: String,
    number: String? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.weight(1f).fillMaxHeight()
            .clip(RoundedCornerShape(17.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = if (number != null) stringResource(R.string.settings_about_join_qq_group) else null,
                onClick = onClick,
            )
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Keep the black QQ silhouette legible in both themes without outlining the logo.
        Box(
            modifier = Modifier.size(56.dp)
                .background(Slate100, RoundedCornerShape(17.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(icon), contentDescription = null)
        }
        Text(
            text = label,
            modifier = Modifier.padding(top = 11.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
        )
        if (number != null) {
            Text(
                text = number,
                modifier = Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.2.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
