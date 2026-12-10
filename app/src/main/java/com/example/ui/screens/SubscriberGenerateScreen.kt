package com.example.ui.screens

import android.app.Activity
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.GeminiAiService
import com.example.ai.SubscriberGenerationResult
import com.example.data.LocalStore
import com.example.model.Prompt
import com.example.ui.components.FeatureBlockedUpdateDialog
import com.example.ui.theme.*
import com.example.update.UpdateManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriberGenerateScreen(
    initialPrompt: Prompt?,
    geminiService: GeminiAiService,
    localStore: LocalStore,
    updateManager: UpdateManager,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val isFeatureBlocked by updateManager.isFeatureBlocked.collectAsState()

    var promptInput by remember {
        mutableStateOf(initialPrompt?.promptText ?: "Cinematic portrait of a celestial android with golden filigree circuitry in deep cosmos --ar 16:9")
    }
    var isGenerating by remember { mutableStateOf(false) }
    var generationResult by remember { mutableStateOf<SubscriberGenerationResult?>(null) }
    var usedGenerationsCount by remember { mutableIntStateOf(localStore.getDailySubscriberGenerations()) }
    var showBlockedDialog by remember { mutableStateOf(false) }

    val maxDailyStudioGenerations = 5
    val remainingGenerations = (maxDailyStudioGenerations - usedGenerationsCount).coerceAtLeast(0)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("AI Image Studio", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Creative Prompt Synthesizer", color = VaultSecondary, fontSize = 11.sp)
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = 60.dp)
        ) {
            // Quota Status Card (Free for all users)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = VaultSurface),
                border = BorderStroke(1.dp, VaultPrimary.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Daily Studio Quota",
                            color = VaultTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "$remainingGenerations of $maxDailyStudioGenerations free generations remaining today",
                            color = VaultTextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    Surface(
                        color = VaultPrimary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "$remainingGenerations/$maxDailyStudioGenerations",
                            color = VaultPrimaryLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Prompt Input Text Field
            Text(
                text = "Prompt Input:",
                color = VaultTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VaultSurfaceVariant,
                    unfocusedContainerColor = VaultSurfaceVariant,
                    focusedBorderColor = VaultPrimary,
                    unfocusedBorderColor = VaultCardBorder,
                    focusedTextColor = Color(0xFFF1F5F9),
                    unfocusedTextColor = Color(0xFFE2E8F0)
                ),
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Generate Button
            Button(
                onClick = {
                    if (isFeatureBlocked) {
                        showBlockedDialog = true
                        return@Button
                    }
                    if (remainingGenerations <= 0) {
                        Toast.makeText(context, "You have reached your $maxDailyStudioGenerations free generations for today! Resets tomorrow.", Toast.LENGTH_LONG).show()
                        return@Button
                    }
                    isGenerating = true
                    generationResult = null
                    coroutineScope.launch {
                        try {
                            val res = geminiService.generateSubscriberImage(promptInput)
                            localStore.incrementSubscriberGenerations()
                            usedGenerationsCount = localStore.getDailySubscriberGenerations()
                            generationResult = res
                        } catch (e: Exception) {
                            Toast.makeText(context, "Generation error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isGenerating = false
                        }
                    }
                },
                enabled = !isGenerating,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VaultPrimary,
                    contentColor = Color.White
                )
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Synthesizing image with Gemini Imagen...", fontSize = 13.sp)
                } else {
                    Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Generate Image ($remainingGenerations left today)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Generation Result Area
            AnimatedVisibility(visible = generationResult != null) {
                val res = generationResult
                if (res != null) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, VaultPrimary.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                        colors = CardDefaults.cardColors(containerColor = VaultSurface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            // MANDATORY PLAY STORE LABEL: "Generated by AI"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color(0xFF1E1738),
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
                                            text = res.generatedByAiBadge,
                                            color = VaultSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Text(
                                    text = "AI Output",
                                    color = VaultTextSecondary,
                                    fontSize = 11.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Generated Image
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            ) {
                                Image(
                                    painter = painterResource(id = res.localDrawableRes ?: R.drawable.img_cyberpunk_portrait),
                                    contentDescription = "Generated image",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Actions: Copy & Share
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clip = ClipData.newPlainText("Generated Prompt", res.prompt)
                                        clipboard.setPrimaryClip(clip)
                                        Toast.makeText(context, "Prompt copied!", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VaultSurfaceVariant,
                                        contentColor = VaultTextPrimary
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Prompt", fontSize = 12.sp)
                                }

                                Button(
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "Generated AI Art from Odin Prompt")
                                            putExtra(Intent.EXTRA_TEXT, "Generated with Odin Prompt:\n${res.prompt}")
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Output"))
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VaultPrimary,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBlockedDialog) {
        FeatureBlockedUpdateDialog(
            featureName = "AI Image Studio",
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
}
