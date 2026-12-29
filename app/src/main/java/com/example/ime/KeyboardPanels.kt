package com.example.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalKeyboardColors

@Composable
fun ClipboardPanel(
    panelHeight: Dp,
    onPasteText: (String) -> Unit,
    onBackToKeys: () -> Unit,
) {
    val context = LocalContext.current
    val kbColors = LocalKeyboardColors.current
    var clips by remember { mutableStateOf(ClipboardHelper.getRecentClips(context)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(panelHeight)
            .background(kbColors.background)
            .padding(horizontal = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBackToKeys,
                modifier = Modifier.testTag("clipboard_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_to_keyboard),
                    tint = kbColors.keyContent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(R.string.label_clipboard_title),
                style = MaterialTheme.typography.titleSmall,
                color = kbColors.keyContent,
            )
        }

        if (clips.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = null,
                        tint = kbColors.keySecondaryContent,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = stringResource(R.string.label_clipboard_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = kbColors.keySecondaryContent,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(clips, key = { it }) { item ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = kbColors.keyBackground,
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPasteText(item) }
                            .testTag("clipboard_item"),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodySmall,
                                color = kbColors.keyContent,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    ClipboardHelper.removeClip(item)
                                    clips = clips.filterNot { it == item }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.playground_clear),
                                    tint = kbColors.keySecondaryContent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmojiPanel(
    panelHeight: Dp,
    onEmojiSelected: (String) -> Unit,
    onBackspace: () -> Unit,
    onBackToKeys: () -> Unit,
) {
    val kbColors = LocalKeyboardColors.current
    var selectedCategoryIdx by remember { mutableIntStateOf(0) }
    val category = EmojiCatalog.categories[selectedCategoryIdx]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(panelHeight)
            .background(kbColors.background),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(8),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            items(category.emojis) { emoji ->
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = { onEmojiSelected(emoji) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = emoji, fontSize = 23.sp)
                }
            }
        }

        // Bottom emoji category + ABC / Backspace row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(kbColors.toolbarBackground)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(kbColors.functionalKeyBackground)
                    .clickable(onClick = onBackToKeys)
                    .padding(horizontal = 12.dp)
                    .testTag("emoji_back_abc_button"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "ABC",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kbColors.keyContent,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            EmojiCatalog.categories.forEachIndexed { idx, cat ->
                val selected = idx == selectedCategoryIdx
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) kbColors.pillBackground else kbColors.toolbarBackground,
                        )
                        .clickable { selectedCategoryIdx = idx },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = cat.icon, fontSize = 19.sp)
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = onBackspace,
                modifier = Modifier.testTag("emoji_backspace_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = stringResource(R.string.cd_backspace),
                    tint = kbColors.keyContent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
