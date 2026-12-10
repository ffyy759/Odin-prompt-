package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdMobConfig
import com.example.ads.AdMobManager
import com.example.data.LocalStore
import com.example.data.PromptRepository
import com.example.model.Prompt
import com.example.ui.components.PromptCard
import com.example.ui.components.RealAdMobPromptDialog
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedPromptsScreen(
    repository: PromptRepository,
    localStore: LocalStore,
    onBack: () -> Unit,
    onNavigateToGenerate: (Prompt) -> Unit
) {
    val context = LocalContext.current
    val allPrompts by repository.prompts.collectAsState()
    val bookmarks by localStore.bookmarks.collectAsState()

    var promptToUnlock by remember { mutableStateOf<Prompt?>(null) }
    var showAdDialog by remember { mutableStateOf(false) }

    val savedAdManager = remember(context) {
        AdMobManager(
            context = context,
            adUnitId = AdMobConfig.dailyPromptUnlockAdUnitId,
            tag = "SavedUnlockAdMob"
        )
    }

    LaunchedEffect(Unit) {
        savedAdManager.preloadAd(isVipUser = false)
    }

    val bookmarkedPrompts = remember(allPrompts, bookmarks) {
        allPrompts.filter { bookmarks.contains(it.id) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved Prompts", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = VaultSurfaceVariant,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "${bookmarkedPrompts.size}",
                                color = VaultTertiary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = VaultTextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultDarkBackground,
                    titleContentColor = VaultTextPrimary
                )
            )
        },
        containerColor = VaultDarkBackground
    ) { paddingValues ->
        if (bookmarkedPrompts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        tint = VaultTextMuted,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "No Saved Prompts Yet",
                        color = VaultTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tap the bookmark icon on any prompt to save it to your local device vault.",
                        color = VaultTextSecondary,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(bottom = 60.dp)
            ) {
                items(bookmarkedPrompts, key = { it.id }) { prompt ->
                    val isUnlocked = localStore.isPromptUnlocked(prompt.id)
                    val unlockExpiry = localStore.getUnlockExpiry(prompt.id)

                    PromptCard(
                        prompt = prompt,
                        isUnlocked = isUnlocked,
                        isSubscribed = false,
                        isBookmarked = true,
                        unlockExpiry = unlockExpiry,
                        onUnlockClick = {
                            if (isUnlocked) {
                                Toast.makeText(context, "Prompt already unlocked!", Toast.LENGTH_SHORT).show()
                            } else {
                                promptToUnlock = prompt
                                showAdDialog = true
                            }
                        },
                        onBookmarkClick = {
                            localStore.toggleBookmark(prompt.id)
                            Toast.makeText(context, "Removed from Bookmarks", Toast.LENGTH_SHORT).show()
                        },
                        onGenerateSubscriberClick = {
                            onNavigateToGenerate(prompt)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showAdDialog && promptToUnlock != null) {
        val targetPrompt = promptToUnlock
        RealAdMobPromptDialog(
            adManager = savedAdManager,
            isVipUser = false,
            title = "Unlock \"${targetPrompt?.title}\"",
            subtitle = "Watch a brief sponsored video ad to unlock this complete prompt with all camera parameters & negative tokens for 12 hours.",
            buttonText = "Watch Sponsored Ad",
            onRewardEarned = {
                val p = promptToUnlock
                if (p != null) {
                    repository.unlockPrompt(p.id)
                    Toast.makeText(context, "🎉 '${p.title}' unlocked for 12 hours!", Toast.LENGTH_LONG).show()
                }
                showAdDialog = false
                promptToUnlock = null
            },
            onDismiss = {
                showAdDialog = false
                promptToUnlock = null
            }
        )
    }
}
