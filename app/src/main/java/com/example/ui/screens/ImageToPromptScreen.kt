package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.ads.AdMobConfig
import com.example.ads.AdMobManager
import com.example.ai.GeminiAiService
import com.example.ai.ImageToPromptResult
import com.example.ai.TargetAiFormat
import com.example.data.LocalStore
import com.example.model.LocalGeneratedPrompt
import com.example.ui.components.FullscreenImageViewer
import com.example.ui.components.PromptArtworkImage
import com.example.ui.components.RealAdMobPromptDialog
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import com.example.ui.components.FeatureBlockedUpdateDialog
import com.example.update.UpdateManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageToPromptScreen(
    geminiService: GeminiAiService,
    localStore: LocalStore,
    updateManager: UpdateManager
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val isFeatureBlocked by updateManager.isFeatureBlocked.collectAsState()
    val privatePromptsHistory by localStore.userGeneratedPrompts.collectAsState()

    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var selectedPresetDrawable by remember { mutableStateOf<Int?>(R.drawable.img_cyberpunk_portrait) }
    var selectedPresetLabel by remember { mutableStateOf("Cyberpunk Portrait") }

    var selectedFormat by remember { mutableStateOf(TargetAiFormat.GEMINI) }
    var isModelSelectorExpanded by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("All") }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisResult by remember { mutableStateOf<ImageToPromptResult?>(null) }
    var showAdDialog by remember { mutableStateOf(false) }
    var showLimitDialog by remember { mutableStateOf(false) }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var currentAdStep by remember { mutableIntStateOf(1) } // 1 for first ad, 2 for second ad
    var showFullscreenPreview by remember { mutableStateOf(false) }
    var historyFullscreenFile by remember { mutableStateOf<File?>(null) }
    var showApiKeyDialog by remember { mutableStateOf(false) }

    // Ticker to keep the 24-hour rolling countdown updated
    var currentMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentMillis = System.currentTimeMillis()
        }
    }

    val visionGenerationsCount = remember(currentMillis) {
        localStore.getVisionGenerationsCount()
    }
    val canGenerateVision = remember(currentMillis) {
        localStore.canUserGenerateVision()
    }
    val visionResetRemainingMillis = remember(currentMillis) {
        localStore.getVisionResetRemainingMillis()
    }
    val isDailyLimitReached = !canGenerateVision

    fun formatResetCountdown(millis: Long): String {
        val totalMinutes = ((millis + 59999L) / (1000 * 60)).coerceAtLeast(1)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return "${hours}h ${minutes}m"
    }

    // Real AdMob Rewarded Ad Manager for Image to Prompt
    val imageToPromptAdManager = remember(context) {
        AdMobManager(
            context = context,
            adUnitId = AdMobConfig.imageToPromptAdUnitId,
            tag = "ImageToPromptAdMob"
        )
    }

    // Preload ad in advance for smooth playback
    LaunchedEffect(Unit) {
        imageToPromptAdManager.preloadAd(isVipUser = false)
    }

    // Determine whether the selected model requires 1 ad or 2 ads:
    // "Image to Prompt: Gemini and ChatGPT models need 1 rewarded ad. All other models need 2 rewarded ads back to back, with a 'Watch next ad (2/2)' button between them."
    val requiredAdCount = remember(selectedFormat) {
        when (selectedFormat) {
            TargetAiFormat.GEMINI, TargetAiFormat.GPT_IMAGE -> 1
            else -> 2
        }
    }

    // Photo picker launcher (Android zero-permission photo picker)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
            selectedPresetDrawable = null
            selectedPresetLabel = "Uploaded Image"
            analysisResult = null
        }
    }

    fun executeAnalysis() {
        if (!localStore.canUserGenerateVision()) {
            val remaining = localStore.getVisionResetRemainingMillis()
            Toast.makeText(context, "Daily limit reached — resets in ${formatResetCountdown(remaining)}", Toast.LENGTH_LONG).show()
            showLimitDialog = true
            return
        }

        isAnalyzing = true
        analysisResult = null

        coroutineScope.launch {
            try {
                val bitmap = if (selectedImageUri != null) {
                    context.contentResolver.openInputStream(selectedImageUri!!)?.use {
                        BitmapFactory.decodeStream(it)
                    }
                } else if (selectedPresetDrawable != null) {
                    BitmapFactory.decodeResource(context.resources, selectedPresetDrawable!!)
                } else null

                if (bitmap == null) {
                    Toast.makeText(context, "Please choose or upload an image first", Toast.LENGTH_SHORT).show()
                    isAnalyzing = false
                    return@launch
                }

                val result = geminiService.reverseEngineerPrompt(
                    bitmap = bitmap,
                    format = selectedFormat,
                    sampleDescription = selectedPresetLabel,
                    context = context,
                    isVip = false
                )
                analysisResult = result

                // Store strictly on local device storage (never sent to Firebase/server)
                localStore.saveUserGeneratedPrompt(
                    promptText = result.prompt,
                    targetFormat = result.format.displayName,
                    bitmap = bitmap,
                    detectedElements = result.detectedElements,
                    lightingStyle = result.lightingStyle,
                    cameraAngle = result.cameraAngle,
                    modelBadge = result.generatedByAiBadge
                )

                // Record successful generation towards rolling 24-hour limit (Free: 1, VIP: 10)
                localStore.recordSuccessfulVisionGeneration()

                Toast.makeText(context, "Exact prompt generated & saved privately on device!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                val msg = e.message ?: "Generation error. Please try again."
                if (msg.contains("Server busy", ignoreCase = true)) {
                    Toast.makeText(context, "Server busy, please try again later.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "Generation error: $msg", Toast.LENGTH_LONG).show()
                }
            } finally {
                isAnalyzing = false
            }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VaultSecondary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                tint = VaultSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Image to Prompt",
                                color = VaultTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Reverse-engineer any AI artwork",
                                color = VaultTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = { showApiKeyDialog = true },
                            color = VaultSurfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, VaultPrimary.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VpnKey,
                                    contentDescription = "API Keys",
                                    tint = VaultPrimaryLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "API Keys",
                                    color = VaultPrimaryLight,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = VaultPrimary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "AI Vision",
                                color = VaultPrimaryLight,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        },
        containerColor = VaultDarkBackground
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = 80.dp)
        ) {
            // Upload / Selected Image Canvas
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, VaultCardBorder, RoundedCornerShape(20.dp)),
                colors = CardDefaults.cardColors(containerColor = VaultSurface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 360.dp)
                        .background(Color(0xFF0C0A17))
                        .clickable(enabled = selectedImageUri != null || selectedPresetDrawable != null) {
                            showFullscreenPreview = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (selectedImageUri != null) {
                        AsyncImage(
                            model = selectedImageUri,
                            contentDescription = "Uploaded art preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 360.dp)
                        )
                    } else if (selectedPresetDrawable != null) {
                        Image(
                            painter = painterResource(id = selectedPresetDrawable!!),
                            contentDescription = selectedPresetLabel,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 360.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Image,
                                contentDescription = null,
                                tint = VaultTextMuted,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Upload an image or screenshot", color = VaultTextSecondary, fontSize = 13.sp)
                        }
                    }

                    // Top-start indicator badge (Full view hint)
                    if (selectedImageUri != null || selectedPresetDrawable != null) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp),
                            color = Color(0xCC0D0B18),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, VaultCardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = null,
                                    tint = VaultSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Full View", color = VaultTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    // Upload action button overlay
                    Button(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xEE131124),
                            contentColor = VaultSecondary
                        ),
                        border = BorderStroke(1.dp, VaultSecondary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedImageUri != null) "Change Image" else "Upload Image",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Preset visual samples for fast testing in emulator
            Text(
                text = "Or choose a sample aesthetic image:",
                color = VaultTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            val samplePresets = listOf(
                Triple("Cyberpunk", R.drawable.img_cyberpunk_portrait, "Cyberpunk Portrait"),
                Triple("Fantasy Queen", R.drawable.img_fantasy_queen, "Fantasy Queen"),
                Triple("Scandi Decor", R.drawable.img_aesthetic_interior, "Minimalist Interior")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                samplePresets.forEach { (label, resId, desc) ->
                    val isSelected = selectedPresetDrawable == resId && selectedImageUri == null
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                selectedPresetDrawable = resId
                                selectedImageUri = null
                                selectedPresetLabel = desc
                                analysisResult = null
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) VaultPrimary.copy(alpha = 0.2f) else VaultSurfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) VaultPrimary else VaultCardBorder
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = resId),
                                contentDescription = label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                color = if (isSelected) VaultPrimaryLight else VaultTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Privacy & Google AI Processing Disclosure Notice
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF1E1728),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier
                            .size(20.dp)
                            .padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Processing & Privacy Notice",
                            color = Color(0xFFFCD34D),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Images uploaded for analysis are processed by Google's Gemini API under Google's unpaid terms (ai.google.dev/gemini-api/terms). Under these terms, Google may use submitted images and generated prompts to improve its AI models, and human reviewers may review content. Our proxy does not store your images. Please do NOT upload sensitive, private, or confidential photos.",
                            color = VaultTextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "View Google Gemini API Terms ↗",
                            color = VaultTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://ai.google.dev/gemini-api/terms"))
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Visit: https://ai.google.dev/gemini-api/terms", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // AI Model Selection Box Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Target AI Image Model",
                    color = VaultTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = VaultSurfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${TargetAiFormat.values().size} Models",
                        color = VaultSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tap box to change model. Prompts are crafted for your chosen AI generator.",
                color = VaultTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Main Clickable Model Selection Box with Arrow
            val currentBadgeColor = Color(selectedFormat.badgeColorHex)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { isModelSelectorExpanded = !isModelSelectorExpanded },
                shape = RoundedCornerShape(14.dp),
                color = VaultSurface,
                border = BorderStroke(
                    1.5.dp,
                    if (isModelSelectorExpanded) VaultPrimary else VaultCardBorder
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        // Model Icon / Indicator Dot
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(currentBadgeColor.copy(alpha = 0.15f), CircleShape)
                                .border(1.dp, currentBadgeColor.copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = currentBadgeColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = selectedFormat.displayName,
                                    color = VaultTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = currentBadgeColor.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(1.dp, currentBadgeColor.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = selectedFormat.category,
                                        color = currentBadgeColor,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = selectedFormat.subtitle,
                                color = VaultTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Arrow Icon (Points Down when collapsed, Up when expanded)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(
                                if (isModelSelectorExpanded) VaultPrimary.copy(alpha = 0.15f) else VaultSurfaceVariant,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isModelSelectorExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isModelSelectorExpanded) "Collapse models" else "Expand models",
                            tint = if (isModelSelectorExpanded) VaultPrimary else VaultTextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Expandable Models Panel
            AnimatedVisibility(visible = isModelSelectorExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    // Category filter chips
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(TargetAiFormat.categories) { category ->
                            val isCatSelected = selectedCategory == category
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { selectedCategory = category },
                                color = if (isCatSelected) VaultPrimary else VaultSurfaceVariant,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isCatSelected) VaultPrimary else VaultCardBorder
                                )
                            ) {
                                Text(
                                    text = category,
                                    color = if (isCatSelected) Color.White else VaultTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isCatSelected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Filtered Models list
                    val filteredFormats = remember(selectedCategory) {
                        if (selectedCategory == "All") {
                            TargetAiFormat.values().toList()
                        } else {
                            TargetAiFormat.values().filter { it.category == selectedCategory }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        filteredFormats.forEach { format ->
                            val isSelected = selectedFormat == format
                            val badgeColor = Color(format.badgeColorHex)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedFormat = format
                                        isModelSelectorExpanded = false // Automatically close on selection
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) Color(0xFF1E1838) else VaultSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) VaultPrimary else VaultCardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = {
                                                selectedFormat = format
                                                isModelSelectorExpanded = false
                                            },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = VaultPrimary,
                                                unselectedColor = VaultTextMuted
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = format.displayName,
                                                    color = VaultTextPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    color = badgeColor.copy(alpha = 0.18f),
                                                    shape = RoundedCornerShape(4.dp),
                                                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f))
                                                ) {
                                                    Text(
                                                        text = format.category,
                                                        color = badgeColor,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = format.subtitle,
                                                color = VaultTextSecondary,
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Spacer(modifier = Modifier.width(6.dp))

                                    val modelAdCount = if (format == TargetAiFormat.GEMINI || format == TargetAiFormat.GPT_IMAGE) 1 else 2
                                    Surface(
                                        color = Color(0x33000000),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, VaultCardBorder)
                                    ) {
                                        Text(
                                            text = if (modelAdCount == 1) "1 Ad" else "2 Ads",
                                            color = if (modelAdCount == 1) VaultSecondary else VaultTertiary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Usage Banner or Daily Limit Warning
            if (isDailyLimitReached) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF2A151C),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Daily limit reached — resets in ${formatResetCountdown(visionResetRemainingMillis)}",
                                color = Color(0xFFFFA4A4),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "1/1 free generation used. 24h rolling cooldown active.",
                                color = VaultTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = VaultSurfaceVariant,
                    border = BorderStroke(1.dp, VaultCardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = VaultSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Daily Quota: $visionGenerationsCount/1 generation used (rolling 24h)",
                                color = VaultTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = if (requiredAdCount == 1) "1 ad per use" else "2 ads per use",
                            color = VaultTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Generate CTA Button
            Button(
                onClick = {
                    if (isFeatureBlocked) {
                        showBlockedDialog = true
                        return@Button
                    }
                    if (isDailyLimitReached) {
                        showLimitDialog = true
                    } else {
                        // Watch rewarded ad(s) to generate prompt
                        currentAdStep = 1
                        showAdDialog = true
                    }
                },
                enabled = !isAnalyzing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDailyLimitReached) Color(0xFF381A22) else VaultPrimary,
                    contentColor = if (isDailyLimitReached) Color(0xFFFFA4A4) else Color.White
                )
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Synthesizing ${selectedFormat.displayName} Prompt...", fontSize = 14.sp)
                } else if (isDailyLimitReached) {
                    Icon(
                        imageVector = Icons.Default.HourglassBottom,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = Color(0xFFFFA4A4)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Daily limit reached — resets in ${formatResetCountdown(visionResetRemainingMillis)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (requiredAdCount == 1) "Watch Ad (1/1) & Generate Prompt"
                        else "Watch Ad (1/2) & Generate Prompt",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Result Display Card
            AnimatedVisibility(visible = analysisResult != null) {
                val result = analysisResult
                if (result != null) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, VaultSecondary.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                        colors = CardDefaults.cardColors(containerColor = VaultSurface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            // MANDATORY PLAY STORE COMPLIANCE: Direct "Generated by AI" label
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color(0xFF162A3B),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, VaultSecondary.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = VaultSecondary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = result.generatedByAiBadge,
                                            color = VaultSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Surface(
                                    color = VaultSurfaceVariant,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = result.format.displayName,
                                        color = VaultTextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = "Reconstructed Prompt:",
                                color = VaultTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Prompt text box
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VaultSurfaceVariant)
                                    .border(1.dp, VaultCardBorder, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = result.prompt,
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Detected Breakdown details
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    color = Color(0xFF161427),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("Lighting", color = VaultTextMuted, fontSize = 10.sp)
                                        Text(result.lightingStyle, color = VaultTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                Surface(
                                    modifier = Modifier.weight(1f),
                                    color = Color(0xFF161427),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("Angle / Lens", color = VaultTextMuted, fontSize = 10.sp)
                                        Text(result.cameraAngle, color = VaultTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Copy Prompt Button
                            Button(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("Reconstructed Prompt", result.prompt)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Prompt copied to clipboard!", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VaultSecondary,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Copy Prompt", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Local privacy guarantee indicator
                            Surface(
                                color = Color(0x1610B981),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color(0x3310B981))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = VaultAccentGreen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "100% Private On-Device • Saved to local storage only (never uploaded to server)",
                                        color = VaultAccentGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // ============================================================================
            // ON-DEVICE PRIVATE HISTORY (ONLY VISIBLE TO THIS USER ON THIS DEVICE)
            // ============================================================================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = VaultSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "My Generated Prompts",
                        color = VaultTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = VaultSurfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${privatePromptsHistory.size}",
                            color = VaultSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Surface(
                    color = Color(0x1A10B981),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, Color(0x3310B981))
                ) {
                    Text(
                        text = "🔒 Device Local",
                        color = VaultAccentGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "These prompts & images are stored only on this device. No other user or server can see them.",
                color = VaultTextMuted,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (privatePromptsHistory.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = VaultSurface),
                    border = BorderStroke(1.dp, VaultCardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            tint = VaultTextMuted,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No Prompts Generated Yet",
                            color = VaultTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Upload any artwork or photo above to extract its exact Midjourney or ChatGPT prompt.",
                            color = VaultTextSecondary,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                val dateFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    privatePromptsHistory.forEach { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, VaultCardBorder, RoundedCornerShape(16.dp)),
                            colors = CardDefaults.cardColors(containerColor = VaultSurface)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (item.localImageFileName != null && File(item.localImageFileName).exists()) {
                                            val imageFile = remember(item.localImageFileName) { File(item.localImageFileName) }
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF0C0A17))
                                                    .border(1.dp, VaultCardBorder, RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        historyFullscreenFile = imageFile
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = imageFile,
                                                    contentDescription = "Saved artwork - tap to view full",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                        }

                                        Column {
                                            Surface(
                                                color = if (item.targetFormat.contains("Midjourney")) Color(0xFF231D38) else Color(0xFF142436),
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = item.targetFormat,
                                                    color = if (item.targetFormat.contains("Midjourney")) VaultTertiary else VaultSecondary,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = dateFormat.format(Date(item.timestamp)),
                                                color = VaultTextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            localStore.deleteUserGeneratedPrompt(item.id)
                                            Toast.makeText(context, "Prompt deleted from device", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Delete",
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Prompt text container
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(VaultSurfaceVariant)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = item.promptText,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 6
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Button(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val clip = ClipData.newPlainText("Reconstructed Prompt", item.promptText)
                                            clipboard.setPrimaryClip(clip)
                                            Toast.makeText(context, "Prompt copied to clipboard!", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VaultSecondary,
                                            contentColor = Color.Black
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copy Prompt", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Real AdMob Rewarded Ad Dialog for Free Users
    // Rule: Gemini and ChatGPT need 1 ad. All other models need 2 back-to-back ads with "Watch next ad (2/2)" button.
    if (showAdDialog) {
        val isFirstAd = currentAdStep == 1
        val isTwoAdsModel = requiredAdCount == 2

        val title = if (isTwoAdsModel) {
            if (isFirstAd) "Watch Ad (1/2) for ${selectedFormat.displayName}"
            else "Watch Ad (2/2) for ${selectedFormat.displayName}"
        } else {
            "Watch Ad to Synthesize ${selectedFormat.displayName} Prompt"
        }

        val subtitle = if (isTwoAdsModel) {
            if (isFirstAd) "This premium model requires 2 short sponsored ads. Complete Ad 1 now to proceed."
            else "First ad completed! Tap below to watch the final ad and synthesize your ${selectedFormat.displayName} prompt."
        } else {
            "Watch a brief sponsored video ad to reverse-engineer this artwork into an exact ${selectedFormat.displayName} prompt."
        }

        val buttonText = if (isTwoAdsModel) {
            if (isFirstAd) "Watch First Ad (1/2)"
            else "Watch next ad (2/2)"
        } else {
            "Watch Sponsored Ad"
        }

        val stepBadge = if (isTwoAdsModel) {
            if (isFirstAd) "Ad 1 of 2" else "Ad 2 of 2"
        } else null

        RealAdMobPromptDialog(
            adManager = imageToPromptAdManager,
            isVipUser = false,
            title = title,
            subtitle = subtitle,
            stepBadge = stepBadge,
            buttonText = buttonText,
            onRewardEarned = {
                if (isTwoAdsModel && isFirstAd) {
                    // Advance to second ad
                    currentAdStep = 2
                    // Preload second ad immediately so it's ready when user taps "Watch next ad (2/2)"
                    imageToPromptAdManager.preloadAd(isVipUser = false)
                    Toast.makeText(context, "✅ Ad 1 completed! Please watch the next ad to synthesize.", Toast.LENGTH_SHORT).show()
                } else {
                    // All ads completed, grant unlock / execute analysis
                    showAdDialog = false
                    currentAdStep = 1
                    executeAnalysis()
                }
            },
            onDismiss = {
                showAdDialog = false
                currentAdStep = 1
            }
        )
    }

    // Daily Limit Reached Dialog
    if (showLimitDialog) {
        AlertDialog(
            onDismissRequest = { showLimitDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.HourglassBottom,
                        contentDescription = null,
                        tint = VaultTertiary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Daily Limit Reached", color = VaultTextPrimary)
                }
            },
            text = {
                Column {
                    Text(
                        text = "Daily limit reached — resets in ${formatResetCountdown(visionResetRemainingMillis)}",
                        color = VaultTertiary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "You get 1 free AI vision generation per rolling 24 hours. Your limit will reset automatically in ${formatResetCountdown(visionResetRemainingMillis)}.",
                        color = VaultTextSecondary,
                        fontSize = 13.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showLimitDialog = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VaultPrimary,
                        contentColor = Color.White
                    )
                ) {
                    Text("Got It", fontWeight = FontWeight.Bold)
                }
            },
            containerColor = VaultSurface,
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showBlockedDialog) {
        FeatureBlockedUpdateDialog(
            featureName = "AI Vision Reverse-Engineering",
            onUpdateClick = {
                showBlockedDialog = false
                if (activity != null) {
                    updateManager.startUpdate(activity)
                } else {
                    updateManager.openPlayStore(context)
                }
            },
            onDismiss = { showBlockedDialog = false }
        )
    }

    // Full Size Image Viewer Dialog with Pinch-to-Zoom and Pan
    if (showFullscreenPreview && (selectedImageUri != null || selectedPresetDrawable != null)) {
        FullscreenImageViewer(
            imageModel = selectedImageUri ?: selectedPresetDrawable,
            contentDescription = "Full Size Artwork",
            onDismiss = { showFullscreenPreview = false }
        )
    }

    if (historyFullscreenFile != null) {
        FullscreenImageViewer(
            imageModel = historyFullscreenFile,
            contentDescription = "Saved Generated Artwork",
            onDismiss = { historyFullscreenFile = null }
        )
    }

    // Client-Side AI API Keys Configuration Dialog
    if (showApiKeyDialog) {
        var selectedProviderCategory by remember { mutableStateOf("Google Gemini") }
        var currentKeyInput by remember { mutableStateOf(GeminiAiService.getApiKeyForCategory(context, selectedProviderCategory)) }
        var customEndpointInput by remember { mutableStateOf(GeminiAiService.getCustomEndpoint(context)) }
        var customModelInput by remember { mutableStateOf(GeminiAiService.getCustomModelId(context)) }

        val providers = listOf(
            "Google Gemini" to "Gemini API Key (aistudio.google.com)",
            "OpenAI ChatGPT" to "OpenAI API Key (platform.openai.com)",
            "Anthropic Claude" to "Anthropic API Key (console.anthropic.com)",
            "DeepSeek" to "DeepSeek API Key (platform.deepseek.com)",
            "Groq Cloud" to "Groq API Key (console.groq.com)",
            "Mistral AI" to "Mistral API Key (console.mistral.ai)",
            "Together AI" to "Together AI API Key (api.together.xyz)",
            "OpenRouter" to "OpenRouter API Key (openrouter.ai)",
            "Cohere AI" to "Cohere API Key (dashboard.cohere.com)",
            "Perplexity AI" to "Perplexity API Key (perplexity.ai)",
            "Custom & Self-Hosted" to "Custom OpenAI-compatible / Ollama URL"
        )

        Dialog(
            onDismissRequest = { showApiKeyDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.925f)
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                color = VaultSurface,
                border = BorderStroke(1.dp, VaultCardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.VpnKey,
                                contentDescription = null,
                                tint = VaultPrimaryLight,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Configure AI Provider API Keys",
                                color = VaultTextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(onClick = { showApiKeyDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = VaultTextSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Because AI model execution costs are substantial, Odin Prompt operates 100% client-side. Select your preferred AI provider below and enter your personal API key. Keys are stored securely and privately on your device.",
                        color = VaultTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Select Provider Category:",
                        color = VaultTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Provider selection chips
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(providers.map { it.first }) { category ->
                            val isSelected = selectedProviderCategory == category
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        selectedProviderCategory = category
                                        currentKeyInput = GeminiAiService.getApiKeyForCategory(context, category)
                                    },
                                color = if (isSelected) VaultPrimary else VaultSurfaceVariant,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (isSelected) VaultPrimary else VaultCardBorder)
                            ) {
                                Text(
                                    text = category,
                                    color = if (isSelected) Color.White else VaultTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    val helperText = providers.firstOrNull { it.first == selectedProviderCategory }?.second ?: "API Key"
                    Text(
                        text = helperText,
                        color = VaultSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    OutlinedTextField(
                        value = currentKeyInput,
                        onValueChange = { currentKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Paste your API key here (e.g. AIzaSy...)", color = VaultTextMuted, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VaultPrimary,
                            unfocusedBorderColor = VaultCardBorder,
                            focusedTextColor = VaultTextPrimary,
                            unfocusedTextColor = VaultTextPrimary,
                            cursorColor = VaultPrimary
                        )
                    )

                    if (selectedProviderCategory == "Custom & Self-Hosted") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Custom Endpoint URL (OpenAI-compatible / Ollama)",
                            color = VaultSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = customEndpointInput,
                            onValueChange = { customEndpointInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("http://10.0.2.2:11434/v1/chat/completions", color = VaultTextMuted, fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultPrimary,
                                unfocusedBorderColor = VaultCardBorder,
                                focusedTextColor = VaultTextPrimary,
                                unfocusedTextColor = VaultTextPrimary,
                                cursorColor = VaultPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Model ID / Name",
                            color = VaultSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = customModelInput,
                            onValueChange = { customModelInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("llama3 or custom-model", color = VaultTextMuted, fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultPrimary,
                                unfocusedBorderColor = VaultCardBorder,
                                focusedTextColor = VaultTextPrimary,
                                unfocusedTextColor = VaultTextPrimary,
                                cursorColor = VaultPrimary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showApiKeyDialog = false },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, VaultCardBorder)
                        ) {
                            Text("Cancel", color = VaultTextPrimary)
                        }

                        Button(
                            onClick = {
                                GeminiAiService.setApiKeyForCategory(context, selectedProviderCategory, currentKeyInput)
                                if (selectedProviderCategory == "Custom & Self-Hosted") {
                                    GeminiAiService.setCustomEndpoint(context, customEndpointInput)
                                    GeminiAiService.setCustomModelId(context, customModelInput)
                                }
                                Toast.makeText(context, "API Key saved successfully for $selectedProviderCategory!", Toast.LENGTH_SHORT).show()
                                showApiKeyDialog = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = VaultPrimary),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Save Key", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
