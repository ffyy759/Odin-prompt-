package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.Prompt
import com.example.model.UnlockRecord
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun PromptCard(
    prompt: Prompt,
    isUnlocked: Boolean,
    isSubscribed: Boolean,
    isBookmarked: Boolean,
    unlockExpiry: Long,
    onUnlockClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    onGenerateSubscriberClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Reactive countdown ticker
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isUnlocked) {
        if (isUnlocked && !isSubscribed) {
            while (true) {
                delay(1000)
                currentTime = System.currentTimeMillis()
            }
        }
    }

    val unlockRecord = remember(unlockExpiry, currentTime) {
        UnlockRecord(prompt.id, 0L, unlockExpiry)
    }

    var showFullscreenViewer by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(
                1.dp,
                if (isUnlocked || isSubscribed) VaultPrimary.copy(alpha = 0.6f) else VaultCardBorder,
                RoundedCornerShape(20.dp)
            ),
        colors = CardDefaults.cardColors(containerColor = VaultSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Image section - Always shown fully, clearly, in high quality (never blurred, never locked)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                PromptArtworkImage(
                    imageUrl = prompt.sampleImageUrl,
                    localDrawableRes = prompt.localDrawableRes,
                    itemKey = prompt.id,
                    contentDescription = prompt.title,
                    isBlurred = false, // Always crystal clear
                    cornerRadius = 20.dp,
                    backgroundColor = Color(0xFF0C0A17),
                    minHeight = 200.dp,
                    maxHeight = 520.dp,
                    onClick = {
                        showFullscreenViewer = true
                    }
                )

                // Top Gradient Scrim for category & badges
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xB3000000), Color.Transparent)
                            )
                        )
                )

                // Category & Trending badge row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = VaultSurfaceVariant.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, VaultPrimary.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = prompt.category,
                            color = VaultTextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // AI Model Badge if specified
                        if (prompt.targetModel.isNotBlank()) {
                            Surface(
                                color = Color(0xCC0F172A),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, VaultPrimary.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "⚡ ${prompt.targetModel}",
                                        color = VaultPrimaryLight,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        Surface(
                            color = Color(0xCC1A162B),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "🔥", fontSize = 11.sp)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${prompt.trendingScore}",
                                    color = VaultTertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Bookmark button
                        IconButton(
                            onClick = onBookmarkClick,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0x99000000))
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (isBookmarked) "Bookmarked" else "Bookmark",
                                tint = if (isBookmarked) VaultTertiary else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Status badge when unlocked
                if (isUnlocked) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        Surface(
                            color = Color(0xDD0D3A2C),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, VaultAccentGreen)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⏳ ${unlockRecord.remainingTimeFormatted()}",
                                    color = VaultAccentGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Card Body Content (Title + Prompt Text Area)
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = prompt.title,
                        color = VaultTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isUnlocked && !isSubscribed) {
                        Surface(
                            color = VaultPrimary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, VaultPrimary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = VaultPrimaryLight,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Text Locked",
                                    color = VaultPrimaryLight,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isUnlocked || isSubscribed) {
                    // Full prompt text container
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VaultSurfaceVariant)
                            .border(1.dp, VaultCardBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = prompt.promptText,
                            color = Color(0xFFE2E8F0),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Unlocked Action Bar (Copy, Share, Subscriber Generation)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Copy to clipboard button
                            FilledTonalButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("Prompt", prompt.promptText)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Prompt copied to clipboard!", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = VaultPrimary.copy(alpha = 0.2f),
                                    contentColor = VaultPrimaryLight
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // Share native sheet button
                            OutlinedButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Prompt: ${prompt.title}")
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Check out this AI prompt from Odin Prompt:\n\n\"${prompt.promptText}\"\n\nCategory: #${prompt.category}"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Prompt"))
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = VaultTextSecondary),
                                border = BorderStroke(1.dp, VaultCardBorder),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = "Share",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share", fontSize = 12.sp)
                            }
                        }

                        if (isSubscribed && onGenerateSubscriberClick != null) {
                            Button(
                                onClick = onGenerateSubscriberClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VaultTertiary,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "Generate",
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Generate", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    // Prompt TEXT is locked behind an overlay on top of the text area only (not the image)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VaultSurfaceVariant)
                            .border(1.dp, VaultCardBorder, RoundedCornerShape(12.dp))
                    ) {
                        // Blurred / masked placeholder text underneath
                        Text(
                            text = "“${prompt.promptText.take(60)} •••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••••”",
                            color = VaultTextMuted.copy(alpha = 0.35f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .blur(8.dp)
                                .padding(16.dp),
                            maxLines = 3
                        )

                        // Lock Overlay on top of the text area only
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color(0xDD0C0A19))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Button(
                                    onClick = onUnlockClick,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VaultPrimary,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayCircle,
                                        contentDescription = "Watch Ad",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Watch ad to unlock this prompt",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Unlocks complete text for 12 hours",
                                    color = VaultTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFullscreenViewer) {
        FullscreenImageViewer(
            imageModel = prompt.sampleImageUrl.takeIf { it.isNotBlank() },
            drawableRes = prompt.localDrawableRes,
            contentDescription = prompt.title,
            onDismiss = { showFullscreenViewer = false }
        )
    }
}
