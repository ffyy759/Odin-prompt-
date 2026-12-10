package com.example.ui.components

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ads.AdMobConfig
import com.example.ads.AdMobManager
import com.example.ads.RewardedAdState
import com.example.ui.theme.*

/**
 * Modal prompt to display before showing a real AdMob rewarded ad.
 *
 * Rules:
 * - Load the ad in advance (done via adManager.preloadAd).
 * - Show the ad ONLY after user explicitly taps the "Watch Ad Now" button.
 * - Grant unlock ONLY in the onUserEarnedReward callback.
 * - If ad fails to load, show a friendly message and a Retry button. Do not unlock anything.
 * - For multi-step (e.g., ad 1 of 2 or ad 2 of 2), displays appropriate counter and buttons.
 */
@Composable
fun RealAdMobPromptDialog(
    adManager: AdMobManager,
    isVipUser: Boolean,
    title: String,
    subtitle: String,
    stepBadge: String? = null, // e.g. "Ad 1 of 2" or "Ad 2 of 2"
    buttonText: String = "Watch Ad Now",
    onRewardEarned: () -> Unit,
    onDismiss: () -> Unit
) {
    // VIP users must never see or load any ad
    if (isVipUser) {
        LaunchedEffect(Unit) {
            onRewardEarned()
            onDismiss()
        }
        return
    }

    val context = LocalContext.current
    val activity = remember(context) { AdMobManager.findActivity(context) }
    val adState by adManager.adState.collectAsState()

    // Ensure ad is requested / preloading
    LaunchedEffect(isVipUser) {
        if (!isVipUser) {
            adManager.preloadAd(isVipUser = false)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F0C1E)),
            shape = RoundedCornerShape(24.dp),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = Brush.verticalGradient(listOf(VaultPrimary, VaultSecondary))
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header: AdMob Badge & Close Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = Color(0xFF262046),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (AdMobConfig.USE_TEST_ADS) "Ad • Google AdMob (Test Mode)" else "Ad • Google AdMob",
                                color = VaultTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        if (stepBadge != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = VaultTertiary.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp),
                                border = CardDefaults.outlinedCardBorder().copy(
                                    brush = Brush.horizontalGradient(listOf(VaultTertiary, VaultTertiary))
                                )
                            ) {
                                Text(
                                    text = stepBadge,
                                    color = VaultTertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = VaultTextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Hero Graphic Box
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(VaultPrimary.copy(alpha = 0.35f), Color.Transparent)
                            )
                        )
                        .border(1.dp, VaultPrimary.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (adState is RewardedAdState.Error) Icons.Default.ErrorOutline else Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (adState is RewardedAdState.Error) VaultAccentRed else VaultSecondary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = title,
                    color = VaultTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = subtitle,
                    color = VaultTextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Status and Call-to-Action depending on Ad State
                when (val state = adState) {
                    is RewardedAdState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = VaultPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Preparing sponsored ad...",
                                color = VaultTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }

                    is RewardedAdState.Error -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = VaultAccentRed.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = Brush.horizontalGradient(
                                    listOf(VaultAccentRed.copy(alpha = 0.5f), VaultAccentRed.copy(alpha = 0.5f))
                                )
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = state.message,
                                    color = VaultAccentRed,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 16.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Reward was not granted because the ad could not be loaded.",
                                    color = VaultTextSecondary,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Friendly Retry Button (does not unlock anything)
                        Button(
                            onClick = {
                                adManager.resetError()
                                adManager.preloadAd(isVipUser = false)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = VaultSurfaceVariant),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = VaultTextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry Loading Ad", color = VaultTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    is RewardedAdState.Ready, RewardedAdState.Idle, RewardedAdState.Showing -> {
                        Button(
                            onClick = {
                                if (activity != null) {
                                    adManager.showAd(
                                        activity = activity,
                                        isVipUser = false,
                                        onRewardEarned = {
                                            onRewardEarned()
                                        },
                                        onAdClosed = {
                                            // Handled internally by flow
                                        },
                                        onError = {
                                            // Error shown on dialog
                                        }
                                    )
                                }
                            },
                            enabled = state is RewardedAdState.Ready && activity != null,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VaultPrimary,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = buttonText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
