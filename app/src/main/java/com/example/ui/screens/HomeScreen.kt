package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ads.AdMobConfig
import com.example.ads.AdMobManager
import com.example.data.LocalStore
import com.example.data.PromptRepository
import com.example.model.Prompt
import com.example.model.PromptCategory
import com.example.model.TARGET_AI_MODELS
import com.example.ui.components.FullscreenImageViewer
import com.example.ui.components.PromptArtworkImage
import com.example.ui.components.PromptCard
import com.example.ui.components.RealAdMobPromptDialog
import com.example.ui.theme.*
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import android.app.Activity
import com.example.ui.components.UpdateAvailableDialog
import com.example.update.UpdateManager
import com.example.update.UpdateState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: PromptRepository,
    localStore: LocalStore,
    updateManager: UpdateManager,
    onNavigateToImageToPrompt: () -> Unit,
    onNavigateToSaved: () -> Unit,
    onNavigateToAdmin: () -> Unit,
    onNavigateToGenerate: (Prompt) -> Unit,
    onNavigateToPolicy: () -> Unit,
    onNavigateToTerms: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val allPrompts by repository.prompts.collectAsState()
    val isFirestoreConnected by repository.isFirestoreConnected.collectAsState()
    val bookmarks by localStore.bookmarks.collectAsState()
    val lastUnlockTime by localStore.lastUnlockTimestamp.collectAsState()
    val updateState by updateManager.updateState.collectAsState()

    var showManualUpdateDialog by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Quick Refresh function
    val triggerRefresh = {
        if (!isRefreshing) {
            coroutineScope.launch {
                isRefreshing = true
                repository.refreshFromCloud()
                delay(600)
                isRefreshing = false
                Toast.makeText(context, "Prompts refreshed!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Continuous rotation for refresh button during active refresh
    val infiniteTransition = rememberInfiniteTransition(label = "refreshRotation")
    val refreshRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "refreshAngle"
    )

    var selectedCategory by remember { mutableStateOf(PromptCategory.ALL.label) }
    var selectedModel by remember { mutableStateOf("All") }
    var promptToUnlock by remember { mutableStateOf<Prompt?>(null) }
    var showAdDialog by remember { mutableStateOf(false) }

    // Real AdMob Rewarded Ad Manager for Daily Prompt Unlock
    val dailyAdManager = remember(context) {
        AdMobManager(
            context = context,
            adUnitId = AdMobConfig.dailyPromptUnlockAdUnitId,
            tag = "DailyUnlockAdMob"
        )
    }

    // Preload ad in advance for instant playback
    LaunchedEffect(Unit) {
        dailyAdManager.preloadAd(isVipUser = false)
    }

    // Ticker for daily cooldown
    var currentMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentMillis = System.currentTimeMillis()
        }
    }

    val trendingPrompts = remember(allPrompts) {
        repository.getTrendingPrompts().take(5)
    }

    // Dynamic model list: only models used by at least one prompt (order preserved from TARGET_AI_MODELS)
    val availableModels = remember(allPrompts) {
        val usedModels = allPrompts.mapNotNull { it.targetModel.takeIf { m -> m.isNotBlank() } }.toSet()
        listOf("All") + TARGET_AI_MODELS.filter { it in usedModels }
    }

    val filteredPrompts = remember(allPrompts, selectedCategory, selectedModel) {
        val byCat = repository.getPromptsByCategory(selectedCategory)
        if (selectedModel == "All") {
            byCat
        } else {
            byCat.filter { it.targetModel.equals(selectedModel, ignoreCase = true) }
        }
    }

    Scaffold(
        topBar = {
            Surface(
                color = VaultDarkBackground,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Logo & App Name with hidden long-press admin entry point
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onLongPress = {
                                        onNavigateToAdmin()
                                    }
                                )
                            }
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_app_icon),
                            contentDescription = "Odin Prompt Logo",
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Odin Prompt",
                                    color = VaultTextPrimary,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Curated AI Image Prompts",
                                color = VaultTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // Action Icons: Refresh, Saved, Settings
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Quick Refresh Button
                        IconButton(
                            onClick = { triggerRefresh() },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(VaultSurfaceVariant)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Quick Refresh",
                                tint = if (isRefreshing) VaultPrimary else VaultTextPrimary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(if (isRefreshing) refreshRotation else 0f)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Settings / Legal Dropdown Menu
                        var showSettingsMenu by remember { mutableStateOf(false) }

                        Box {
                            IconButton(
                                onClick = { showSettingsMenu = true },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(VaultSurfaceVariant)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Settings & Legal",
                                    tint = VaultTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showSettingsMenu,
                                onDismissRequest = { showSettingsMenu = false },
                                modifier = Modifier.background(VaultSurface)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Check for Updates", color = VaultTextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = VaultPrimaryLight) },
                                    onClick = {
                                        showSettingsMenu = false
                                        updateManager.checkForUpdates(activity = activity) { state ->
                                            when (state) {
                                                is UpdateState.UpdateAvailable -> {
                                                    showManualUpdateDialog = true
                                                }
                                                is UpdateState.UpToDate -> {
                                                    Toast.makeText(context, "Odin Prompt is up to date (v${updateManager.getCurrentVersionName()})", Toast.LENGTH_SHORT).show()
                                                }
                                                is UpdateState.Downloaded -> {
                                                    Toast.makeText(context, "Update downloaded. Restarting to apply...", Toast.LENGTH_SHORT).show()
                                                    updateManager.completeUpdate()
                                                }
                                                is UpdateState.Error -> {
                                                    Toast.makeText(context, "Update status: ${state.message}", Toast.LENGTH_SHORT).show()
                                                }
                                                else -> {}
                                            }
                                        }
                                    }
                                )
                                HorizontalDivider(color = VaultCardBorder)
                                DropdownMenuItem(
                                    text = { Text("Privacy Policy", color = VaultTextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.Security, contentDescription = null, tint = VaultSecondary) },
                                    onClick = {
                                        showSettingsMenu = false
                                        onNavigateToPolicy()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Terms of Service", color = VaultTextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.Gavel, contentDescription = null, tint = VaultTertiary) },
                                    onClick = {
                                        showSettingsMenu = false
                                        onNavigateToTerms()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        containerColor = VaultDarkBackground
    ) { paddingValues ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { triggerRefresh() },
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
            // App Update Notification Banner (if update available or overdue)
            if (updateState is UpdateState.UpdateAvailable) {
                val avail = updateState as UpdateState.UpdateAvailable
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clickable { showManualUpdateDialog = true },
                        colors = CardDefaults.cardColors(
                            containerColor = if (avail.isOverdue) Color(0xFF381216) else Color(0xFF182238)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (avail.isOverdue) Color(0xFFEF4444) else VaultPrimary)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = if (avail.isOverdue) Icons.Filled.WarningAmber else Icons.Filled.SystemUpdate,
                                    contentDescription = null,
                                    tint = if (avail.isOverdue) Color(0xFFEF4444) else VaultPrimaryLight,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (avail.isOverdue) "Critical Update Overdue (${avail.stalenessDays}d)" else "New Update Available (v${avail.availableVersionCode})",
                                        color = VaultTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (avail.isOverdue) "AI features locked until updated" else "Tap to install latest update from Google Play",
                                        color = if (avail.isOverdue) Color(0xFFFFA4A4) else VaultTextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    activity?.let { updateManager.startUpdate(it) } ?: updateManager.openPlayStore(context)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (avail.isOverdue) Color(0xFFEF4444) else VaultPrimary
                                )
                            ) {
                                Text("Update", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Daily Prompt Unlock Status Banner
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161427)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, VaultPrimary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(VaultAccentGreen.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = "Status",
                                tint = VaultAccentGreen,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Daily Prompt Unlocks",
                                color = VaultTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Watch a short sponsored ad to unlock any prompt for 12 hours",
                                color = VaultTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // "Trending Today" Horizontal Section
            item {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = "🔥", fontSize = 18.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Trending Today",
                                color = VaultTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Most Unlocked",
                            color = VaultTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(trendingPrompts, key = { it.id }) { prompt ->
                            val isUnlocked = localStore.isPromptUnlocked(prompt.id)
                            TrendingPromptMiniCard(
                                prompt = prompt,
                                isUnlocked = isUnlocked,
                                onClick = {
                                    if (isUnlocked) {
                                        Toast.makeText(context, "Prompt already unlocked!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        promptToUnlock = prompt
                                        showAdDialog = true
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Category Filter Chips
            item {
                Column(modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Explore Library",
                            color = VaultTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "(${filteredPrompts.size})",
                            color = VaultTextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(PromptCategory.values()) { category ->
                            val isSelected = selectedCategory.equals(category.label, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedCategory = category.label },
                                label = {
                                    Text(
                                        text = "${category.icon} ${category.label}",
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = VaultPrimary,
                                    selectedLabelColor = Color.White,
                                    containerColor = VaultSurfaceVariant,
                                    labelColor = VaultTextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = VaultCardBorder,
                                    selectedBorderColor = VaultPrimary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Second Horizontal Filter Row: Target AI Model
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Model",
                            color = VaultTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        if (selectedModel != "All") {
                            Surface(
                                color = VaultPrimary.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = selectedModel,
                                    color = VaultPrimaryLight,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(availableModels) { modelName ->
                            val isSelected = selectedModel.equals(modelName, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedModel = modelName },
                                label = {
                                    Text(
                                        text = if (modelName == "All") "✨ All" else "⚡ $modelName",
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = VaultSecondary,
                                    selectedLabelColor = Color.White,
                                    containerColor = VaultSurfaceVariant,
                                    labelColor = VaultTextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = VaultCardBorder,
                                    selectedBorderColor = VaultSecondary
                                )
                            )
                        }
                    }
                }
            }

            // Main Vertical Prompts List
            if (filteredPrompts.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (!isFirestoreConnected && allPrompts.isEmpty()) {
                            CircularProgressIndicator(
                                color = VaultPrimary,
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Loading prompts from cloud...",
                                color = VaultTextSecondary,
                                fontSize = 14.sp
                            )
                        } else {
                            Text(text = "🔍", fontSize = 36.sp)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (allPrompts.isEmpty()) "No Prompts in Library" else "No prompts found",
                                color = VaultTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (allPrompts.isEmpty()) "No prompts available yet in the library." else "No prompts match \"$selectedCategory\" with model \"$selectedModel\".",
                                color = VaultTextSecondary,
                                fontSize = 13.sp
                            )
                            if (allPrompts.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                OutlinedButton(
                                    onClick = {
                                        selectedCategory = PromptCategory.ALL.label
                                        selectedModel = "All"
                                    }
                                ) {
                                    Text("Reset Filters")
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredPrompts, key = { it.id }) { prompt ->
                    val isUnlocked = localStore.isPromptUnlocked(prompt.id)
                    val isBookmarked = bookmarks.contains(prompt.id)
                    val unlockExpiry = localStore.getUnlockExpiry(prompt.id)

                    PromptCard(
                        prompt = prompt,
                        isUnlocked = isUnlocked,
                        isSubscribed = false,
                        isBookmarked = isBookmarked,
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
                            val added = localStore.toggleBookmark(prompt.id)
                            Toast.makeText(
                                context,
                                if (added) "Saved to Bookmarks" else "Removed from Bookmarks",
                                Toast.LENGTH_SHORT
                            ).show()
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
}

    // Real AdMob Rewarded Ad Prompt Dialog for Daily Prompt Unlock
    if (showAdDialog && promptToUnlock != null) {
        val targetPrompt = promptToUnlock
        RealAdMobPromptDialog(
            adManager = dailyAdManager,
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

    if (showManualUpdateDialog && updateState is UpdateState.UpdateAvailable) {
        UpdateAvailableDialog(
            updateState = updateState as UpdateState.UpdateAvailable,
            onUpdateClick = {
                showManualUpdateDialog = false
                activity?.let { updateManager.startUpdate(it) } ?: updateManager.openPlayStore(context)
            },
            onDismiss = { showManualUpdateDialog = false }
        )
    }
}

@Composable
fun TrendingPromptMiniCard(
    prompt: Prompt,
    isUnlocked: Boolean,
    onClick: () -> Unit
) {
    var showFullscreenViewer by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .width(170.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = VaultSurface),
        border = BorderStroke(1.dp, VaultCardBorder)
    ) {
        Column {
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
                    cornerRadius = 14.dp,
                    backgroundColor = Color(0xFF0C0A17),
                    minHeight = 110.dp,
                    maxHeight = 220.dp,
                    onClick = {
                        showFullscreenViewer = true
                    }
                )

                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "🔥", fontSize = 10.sp)
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "${prompt.trendingScore}",
                            color = VaultTertiary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = prompt.title,
                    color = VaultTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = if (prompt.targetModel.isNotBlank()) "${prompt.category} • ${prompt.targetModel}" else prompt.category,
                    color = VaultTextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1
                )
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

fun formatCooldown(millis: Long): String {
    if (millis <= 0) return "Ready now!"
    val hours = millis / (1000 * 60 * 60)
    val minutes = (millis % (1000 * 60 * 60)) / (1000 * 60)
    val seconds = (millis % (1000 * 60)) / 1000
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}
