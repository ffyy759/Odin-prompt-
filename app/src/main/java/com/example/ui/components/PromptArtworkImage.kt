package com.example.ui.components

import android.util.Log
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "PromptArtworkImage"

/**
 * Normalizes image URLs (especially ImageKit or proxy endpoints) by trimming whitespaces,
 * removing problematic trailing transformation queries, or ensuring proper scheme.
 */
fun sanitizeArtworkUrl(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    var url = rawUrl.trim()
    if (url.contains("pub-r2.promptvault.ai")) return null
    if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("content://") && !url.startsWith("file://")) {
        url = "https://$url"
    }
    return url
}

/**
 * Modern image display component that respects original aspect ratio without cropping (object-fit: contain / wrapContentHeight),
 * framed with a subtle dark background and rounded corners.
 * Includes automatic retry with exponential backoff (up to 2 retries) before showing a failed state,
 * detailed debug logging of actual failed URLs and causes, and a manual retry button.
 */
@Composable
fun PromptArtworkImage(
    imageUrl: String?,
    localDrawableRes: Int? = null,
    itemKey: String? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    backgroundColor: Color = Color(0xFF0C0A17),
    isBlurred: Boolean = false,
    blurRadius: Dp = 14.dp,
    minHeight: Dp = 180.dp,
    maxHeight: Dp = 480.dp,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val cleanUrl = remember(imageUrl) { sanitizeArtworkUrl(imageUrl) }
    val stableKey = remember(itemKey, cleanUrl) { itemKey ?: cleanUrl ?: "" }

    // User or automatic reload key tied to this item's identity
    var reloadKey by remember(stableKey, cleanUrl) { mutableIntStateOf(0) }
    // Automatic retry counter (up to 2 retries with exponential backoff)
    var autoRetryCount by remember(stableKey, cleanUrl) { mutableIntStateOf(0) }
    var isAutoRetrying by remember(stableKey, cleanUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .background(backgroundColor)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        // Priority 1: If cleanUrl is present, always load the item's own unique image URL
        if (!cleanUrl.isNullOrBlank()) {
            key(stableKey, cleanUrl, reloadKey) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(cleanUrl)
                        .memoryCacheKey(cleanUrl)
                        .diskCacheKey(cleanUrl)
                        .crossfade(300)
                        .build(),
                    contentDescription = contentDescription,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minHeight, max = maxHeight)
                        .then(if (isBlurred) Modifier.blur(blurRadius) else Modifier)
                ) {
                    val state = painter.state
                    when (state) {
                        is AsyncImagePainter.State.Loading -> {
                            SkeletonPlaceholder(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(minHeight)
                            )
                        }
                        is AsyncImagePainter.State.Error -> {
                            val errorThrowable = state.result.throwable
                            Log.w(
                                TAG,
                                "Image failed to load: key='$stableKey', url='$cleanUrl', attempt=$autoRetryCount, error=${errorThrowable.message}"
                            )

                            if (autoRetryCount < 2 && !isAutoRetrying) {
                                // Exponential backoff retry: 1st retry after 1000ms, 2nd retry after 2000ms
                                LaunchedEffect(stableKey, cleanUrl, autoRetryCount) {
                                    isAutoRetrying = true
                                    val backoffDelayMs = (1000L * (1L shl autoRetryCount)) // 1000ms, then 2000ms
                                    Log.d(TAG, "Scheduling retry #${autoRetryCount + 1} for '$cleanUrl' in ${backoffDelayMs}ms...")
                                    delay(backoffDelayMs)
                                    autoRetryCount++
                                    isAutoRetrying = false
                                    reloadKey++
                                }

                                // Show soft loading skeleton while auto-retrying
                                SkeletonPlaceholder(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(minHeight)
                                )
                            } else if (localDrawableRes != null) {
                                // Fallback to local drawable ONLY if network load failed after all retries
                                Image(
                                    painter = painterResource(id = localDrawableRes),
                                    contentDescription = contentDescription,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = minHeight, max = maxHeight)
                                        .then(if (isBlurred) Modifier.blur(blurRadius) else Modifier)
                                )
                            } else {
                                // Exhausted retries: show interactive failed state with manual retry button
                                ImageErrorState(
                                    onRetry = {
                                        Log.d(TAG, "Manual retry triggered for '$cleanUrl'")
                                        autoRetryCount = 0
                                        isAutoRetrying = false
                                        reloadKey++
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(minHeight)
                                )
                            }
                        }
                        is AsyncImagePainter.State.Success -> {
                            // Reset retry count on successful load
                            LaunchedEffect(stableKey, cleanUrl) {
                                autoRetryCount = 0
                                isAutoRetrying = false
                            }
                            SubcomposeAsyncImageContent(
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = minHeight, max = maxHeight)
                            )
                        }
                        else -> {
                            SubcomposeAsyncImageContent(
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = minHeight, max = maxHeight)
                            )
                        }
                    }
                }
            }
        } else if (localDrawableRes != null) {
            // Priority 2: Only fallback to local drawable resource if item genuinely has no network imageUrl
            Image(
                painter = painterResource(id = localDrawableRes),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight, max = maxHeight)
                    .then(if (isBlurred) Modifier.blur(blurRadius) else Modifier)
            )
        } else {
            // Empty placeholder state
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(minHeight),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = null,
                    tint = Color(0xFF3B3558),
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

@Composable
fun SkeletonPlaceholder(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "skeleton_shimmer")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    Box(
        modifier = modifier
            .background(Color(0xFF1E1A33).copy(alpha = alpha)),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            color = Color(0xFF6366F1).copy(alpha = 0.6f),
            strokeWidth = 2.dp
        )
    }
}

@Composable
fun ImageErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Color(0xFF161226))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.BrokenImage,
            contentDescription = null,
            tint = Color(0xFFEF4444).copy(alpha = 0.8f),
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Image failed to load",
            color = Color(0xFFFFA4A4),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onRetry,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.6f))
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Retry",
                tint = Color(0xFFE2E8F0),
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Tap to retry",
                color = Color(0xFFE2E8F0),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
