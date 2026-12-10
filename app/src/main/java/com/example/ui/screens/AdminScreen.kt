package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.ImageKitUploadService
import com.example.data.LocalStore
import com.example.data.PromptRepository
import com.example.model.Prompt
import com.example.model.PromptCategory
import com.example.model.TARGET_AI_MODELS
import com.example.ui.components.FullscreenImageViewer
import com.example.ui.components.PromptArtworkImage
import com.example.ui.theme.*
import com.example.util.FirebaseManager
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    repository: PromptRepository,
    localStore: LocalStore,
    onBack: () -> Unit,
    onNavigateToPrivacy: () -> Unit = {},
    onNavigateToTerms: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isAdminLoggedIn by localStore.isAdminLoggedIn.collectAsState()
    val prompts by repository.prompts.collectAsState()
    val isFirestoreConnected by repository.isFirestoreConnected.collectAsState()

    val firebaseAuth = remember {
        FirebaseManager.getAuth(context)
    }

    var firebaseUser by remember { mutableStateOf(firebaseAuth?.currentUser) }
    var isLoadingAuth by remember { mutableStateOf(false) }
    var authErrorMessage by remember { mutableStateOf<String?>(null) }
    var userRole by remember { mutableStateOf("loading") } // "admin", "user", "loading"

    // Listen to auth changes and fetch user role from Firestore /users/{uid}
    DisposableEffect(firebaseAuth) {
        val auth = firebaseAuth
        if (auth != null) {
            val listener = FirebaseAuth.AuthStateListener { a ->
                val currentUser = a.currentUser
                firebaseUser = currentUser
                if (currentUser != null) {
                    val uid = currentUser.uid
                    val email = currentUser.email ?: ""
                    
                    // Fetch role from Firestore
                    FirebaseFirestore.getInstance().collection("users").document(uid)
                        .get()
                        .addOnSuccessListener { doc ->
                            val role = doc.getString("role")?.trim() ?: "user"
                            userRole = role
                            val isAdmin = role.equals("admin", ignoreCase = true)
                            localStore.setAdminLoggedIn(isAdmin)
                        }
                        .addOnFailureListener {
                            // If user doc not yet created or offline, default to user
                            userRole = "user"
                            localStore.setAdminLoggedIn(false)
                        }
                } else {
                    userRole = "user"
                    localStore.setAdminLoggedIn(false)
                }
            }
            auth.addAuthStateListener(listener)
            onDispose {
                auth.removeAuthStateListener(listener)
            }
        } else {
            onDispose {}
        }
    }

    val isAuthorized = firebaseUser != null
    val isAdmin = userRole.equals("admin", ignoreCase = true)

    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showPromptDialog by remember { mutableStateOf(false) }
    var editingPrompt by remember { mutableStateOf<Prompt?>(null) }
    var promptToDelete by remember { mutableStateOf<Prompt?>(null) }
    var isDeletingPrompt by remember { mutableStateOf(false) }
    var fullscreenViewerPrompt by remember { mutableStateOf<Prompt?>(null) }
    var fullscreenViewerUri by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Odin Prompt Admin Portal",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = if (isAuthorized) {
                                val userEmail = firebaseUser?.email ?: "Logged In"
                                val roleTag = if (isAdmin) "[Admin]" else "[Restricted]"
                                "$roleTag $userEmail"
                            } else {
                                "Administrator Access"
                            },
                            color = if (isAdmin) VaultAccentGreen else if (isAuthorized) VaultSecondary else VaultTertiary,
                            fontSize = 11.sp
                        )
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
                actions = {
                    IconButton(onClick = onNavigateToPrivacy) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "Privacy Policy",
                            tint = VaultTextSecondary
                        )
                    }
                    if (isAuthorized) {
                        TextButton(
                            onClick = {
                                firebaseAuth?.signOut()
                                firebaseUser = null
                                userRole = "user"
                                localStore.setAdminLoggedIn(false)
                                Toast.makeText(context, "Logged out successfully", Toast.LENGTH_SHORT).show()
                                onBack()
                            }
                        ) {
                            Text("Logout", color = VaultAccentRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultDarkBackground,
                    titleContentColor = VaultTextPrimary
                )
            )
        },
        floatingActionButton = {
            // Only admin can add new prompts
            if (isAuthorized && isAdmin) {
                FloatingActionButton(
                    onClick = {
                        editingPrompt = null
                        showPromptDialog = true
                    },
                    containerColor = VaultPrimary,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Prompt")
                }
            }
        },
        containerColor = VaultDarkBackground
    ) { paddingValues ->
        if (!isAuthorized) {
            // Admin Sign In Screen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = VaultSurface),
                    border = BorderStroke(1.dp, VaultCardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = VaultTertiary.copy(alpha = 0.15f),
                            modifier = Modifier.size(60.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = VaultTertiary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Admin Portal Sign In",
                            color = VaultTextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Enter your administrator credentials to access prompt management and system controls.",
                            color = VaultTextSecondary,
                            fontSize = 11.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            lineHeight = 15.sp
                        )

                        authErrorMessage?.let { error ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                color = Color(0xFF331616),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, VaultAccentRed.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = error,
                                    color = VaultAccentRed,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(8.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("Admin Email Address") },
                            placeholder = { Text("admin@odinprompt.app") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultPrimary,
                                unfocusedBorderColor = VaultCardBorder,
                                focusedTextColor = VaultTextPrimary,
                                unfocusedTextColor = VaultTextPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Admin Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultPrimary,
                                unfocusedBorderColor = VaultCardBorder,
                                focusedTextColor = VaultTextPrimary,
                                unfocusedTextColor = VaultTextPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = {
                                val email = emailInput.trim()
                                val password = passwordInput.trim()

                                if (email.isBlank() || password.isBlank()) {
                                    Toast.makeText(context, "Please enter email and password", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                if (password.length < 6) {
                                    Toast.makeText(context, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }

                                val auth = firebaseAuth ?: FirebaseManager.getAuth(context)

                                if (auth == null) {
                                    authErrorMessage = "Firebase Authentication is not available. Please verify network or config."
                                    return@Button
                                }

                                isLoadingAuth = true
                                authErrorMessage = null

                                // Admin Sign In Flow
                                auth.signInWithEmailAndPassword(email, password)
                                    .addOnSuccessListener { authResult ->
                                        val user = authResult.user
                                        firebaseUser = user
                                        if (user != null) {
                                            FirebaseFirestore.getInstance().collection("users")
                                                .document(user.uid)
                                                .get()
                                                .addOnSuccessListener { doc ->
                                                    isLoadingAuth = false
                                                    val role = doc.getString("role")?.trim() ?: "user"
                                                    userRole = role
                                                    val isAdminRole = role.equals("admin", ignoreCase = true)
                                                    localStore.setAdminLoggedIn(isAdminRole)
                                                    if (isAdminRole) {
                                                        Toast.makeText(context, "Welcome back, Admin!", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        authErrorMessage = "Access Denied: Account '${user.email}' does not have administrator privileges."
                                                        Toast.makeText(context, "Access Denied: Admin role required.", Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                                .addOnFailureListener {
                                                    isLoadingAuth = false
                                                    userRole = "user"
                                                    localStore.setAdminLoggedIn(false)
                                                    authErrorMessage = "Could not verify admin role: ${it.localizedMessage}"
                                                    Toast.makeText(context, "Admin verification failed", Toast.LENGTH_SHORT).show()
                                                }
                                        } else {
                                            isLoadingAuth = false
                                        }
                                    }
                                    .addOnFailureListener { error ->
                                        isLoadingAuth = false
                                        val msg = error.localizedMessage ?: "Invalid email or password"
                                        authErrorMessage = msg
                                        Toast.makeText(context, "Login Error: $msg", Toast.LENGTH_LONG).show()
                                    }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !isLoadingAuth,
                            colors = ButtonDefaults.buttonColors(containerColor = VaultPrimary)
                        ) {
                            if (isLoadingAuth) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Sign In as Admin",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onNavigateToPrivacy) {
                                Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(15.dp), tint = VaultPrimaryLight)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Privacy Policy", color = VaultPrimaryLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text("•", color = VaultTextMuted)
                            TextButton(onClick = onNavigateToTerms) {
                                Icon(Icons.Default.Gavel, contentDescription = null, modifier = Modifier.size(15.dp), tint = VaultTertiary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Terms of Service", color = VaultTertiary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        } else {
            // Authorized Admin Dashboard
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(16.dp)
            ) {
                item {
                    // Profile Header Card showing Account Name, Email, and Role Badge
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = VaultSurfaceVariant),
                        border = BorderStroke(1.dp, if (isAdmin) VaultAccentGreen.copy(alpha = 0.4f) else VaultCardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isAdmin) VaultAccentGreen.copy(alpha = 0.2f) else VaultPrimary.copy(alpha = 0.2f),
                                modifier = Modifier.size(50.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isAdmin) Icons.Default.AdminPanelSettings else Icons.Default.Person,
                                        contentDescription = null,
                                        tint = if (isAdmin) VaultAccentGreen else VaultPrimary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = firebaseUser?.displayName?.takeIf { it.isNotBlank() }
                                        ?: firebaseUser?.email?.substringBefore("@") ?: "User Account",
                                    color = VaultTextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = firebaseUser?.email ?: "",
                                    color = VaultTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isAdmin) VaultAccentGreen.copy(alpha = 0.15f) else VaultTertiary.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, if (isAdmin) VaultAccentGreen else VaultTertiary)
                            ) {
                                Text(
                                    text = if (isAdmin) "ADMIN" else "USER",
                                    color = if (isAdmin) VaultAccentGreen else VaultTertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (!isAdmin) {
                        Surface(
                            color = VaultSurface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VaultCardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Info, contentDescription = null, tint = VaultTertiary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "You are logged in with User access (view only). Editing or adding prompts is restricted to Admin accounts.",
                                    color = VaultTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = VaultSurfaceVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Total Prompts", color = VaultTextMuted, fontSize = 11.sp)
                                Text("${prompts.size}", color = VaultTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Database", color = VaultTextMuted, fontSize = 11.sp)
                                Text(
                                    text = if (isFirestoreConnected) "Firestore Synced" else "Active",
                                    color = VaultAccentGreen,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Images", color = VaultTextMuted, fontSize = 11.sp)
                                Text("ImageKit", color = VaultSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Legal & Policies Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = VaultSurfaceVariant),
                        border = BorderStroke(1.dp, VaultCardBorder)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Legal & Privacy Documents",
                                color = VaultTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onNavigateToPrivacy,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, VaultCardBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VaultTextPrimary)
                                ) {
                                    Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp), tint = VaultPrimaryLight)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Privacy Policy", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onNavigateToTerms,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, VaultCardBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VaultTextPrimary)
                                ) {
                                    Icon(Icons.Default.Gavel, contentDescription = null, modifier = Modifier.size(16.dp), tint = VaultTertiary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Terms of Service", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Curated Prompts in Firestore (${prompts.size})",
                        color = VaultTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                items(prompts, key = { it.id }) { prompt ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = VaultSurface),
                        border = BorderStroke(1.dp, VaultCardBorder)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prompt.title, color = VaultTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text(
                                        text = "Category: ${prompt.category}${if (prompt.targetModel.isNotBlank()) " • Model: ${prompt.targetModel}" else ""} • 🔥 ${prompt.trendingScore} unlocks",
                                        color = VaultTextSecondary,
                                        fontSize = 11.sp
                                    )
                                }

                                if (isAdmin) {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingPrompt = prompt
                                                showPromptDialog = true
                                            }
                                        ) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "Edit", tint = VaultSecondary)
                                        }
                                        IconButton(
                                            onClick = {
                                                promptToDelete = prompt
                                            }
                                        ) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = VaultAccentRed)
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "ID: ${prompt.id} | Image: ${prompt.sampleImageUrl}",
                                color = VaultTextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
                            )

                            if (prompt.sampleImageUrl.isNotBlank() || prompt.localDrawableRes != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                PromptArtworkImage(
                                    imageUrl = prompt.sampleImageUrl,
                                    localDrawableRes = prompt.localDrawableRes,
                                    itemKey = prompt.id,
                                    contentDescription = prompt.title,
                                    cornerRadius = 10.dp,
                                    backgroundColor = Color(0xFF0C0A17),
                                    minHeight = 120.dp,
                                    maxHeight = 260.dp,
                                    onClick = {
                                        fullscreenViewerPrompt = prompt
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Add / Edit Prompt Dialog (writes to Firestore)
    if (showPromptDialog) {
        var title by remember { mutableStateOf(editingPrompt?.title ?: "") }
        var promptText by remember { mutableStateOf(editingPrompt?.promptText ?: "") }
        var category by remember { mutableStateOf(editingPrompt?.category ?: "Aesthetic") }
        var targetModel by remember { mutableStateOf(editingPrompt?.targetModel ?: "") }
        var sampleImageUrl by remember {
            mutableStateOf(editingPrompt?.sampleImageUrl ?: "https://ik.imagekit.io/2hflzwteu/prompts/sample.webp")
        }
        var imageKitFileId by remember {
            mutableStateOf(editingPrompt?.imageKitFileId ?: "")
        }
        var workerUrl by remember { mutableStateOf(ImageKitUploadService.getWorkerUrl(context)) }
        var isUploadingImage by remember { mutableStateOf(false) }
        var uploadErrorMessage by remember { mutableStateOf<String?>(null) }
        var selectedLocalUri by remember { mutableStateOf<Uri?>(null) }

        val photoPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri: Uri? ->
            if (uri != null) {
                selectedLocalUri = uri
                isUploadingImage = true
                uploadErrorMessage = null
                ImageKitUploadService.setWorkerUrl(context, workerUrl)
                coroutineScope.launch {
                    val result = ImageKitUploadService.uploadImageDetailed(context, uri, targetWorkerUrl = workerUrl)
                    isUploadingImage = false
                    result.onSuccess { uploadRes ->
                        sampleImageUrl = uploadRes.url
                        imageKitFileId = uploadRes.fileId
                        Toast.makeText(context, "Image uploaded to ImageKit! (ID: ${uploadRes.fileId})", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        uploadErrorMessage = err.localizedMessage ?: "Upload via Cloudflare Worker failed"
                        Toast.makeText(context, "Upload issue: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        Dialog(onDismissRequest = { showPromptDialog = false }) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = VaultSurface),
                border = BorderStroke(1.dp, VaultPrimary)
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = if (editingPrompt != null) "Edit Prompt (Firestore)" else "Add Curated Prompt (Firestore)",
                        color = VaultTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category (e.g. Fantasy, Portrait, Aesthetic)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Target AI Model Dropdown (Optional)
                    var isModelMenuExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = isModelMenuExpanded,
                        onExpandedChange = { isModelMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = if (targetModel.isBlank()) "None / Unspecified" else targetModel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Target AI Model (Optional)") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = isModelMenuExpanded)
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultPrimary,
                                unfocusedBorderColor = VaultCardBorder,
                                focusedTextColor = VaultTextPrimary,
                                unfocusedTextColor = VaultTextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = isModelMenuExpanded,
                            onDismissRequest = { isModelMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("None / Unspecified (Default)", color = VaultTextSecondary) },
                                onClick = {
                                    targetModel = ""
                                    isModelMenuExpanded = false
                                }
                            )
                            TARGET_AI_MODELS.forEach { modelName ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = modelName,
                                            color = if (targetModel == modelName) VaultPrimaryLight else VaultTextPrimary,
                                            fontWeight = if (targetModel == modelName) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        targetModel = modelName
                                        isModelMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // ImageKit.io Upload Section
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = VaultSurfaceVariant),
                        border = BorderStroke(
                            1.dp,
                            if (sampleImageUrl.contains("imagekit.io")) VaultAccentGreen.copy(alpha = 0.6f) else VaultCardBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudUpload,
                                        contentDescription = null,
                                        tint = if (sampleImageUrl.contains("imagekit.io")) VaultAccentGreen else VaultSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Sample Image (ImageKit)",
                                        color = VaultTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Button(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !isUploadingImage,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = VaultPrimary),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    if (isUploadingImage) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Uploading...", fontSize = 11.sp)
                                    } else {
                                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Pick Device Image", fontSize = 11.sp)
                                    }
                                }
                            }

                            // Preview Thumbnail
                            if (selectedLocalUri != null || sampleImageUrl.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wrapContentHeight()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF0C0A17)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PromptArtworkImage(
                                        imageUrl = if (selectedLocalUri == null) sampleImageUrl else null,
                                        itemKey = selectedLocalUri?.toString() ?: sampleImageUrl,
                                        contentDescription = "Sample Image Preview",
                                        cornerRadius = 10.dp,
                                        backgroundColor = Color(0xFF0C0A17),
                                        minHeight = 160.dp,
                                        maxHeight = 360.dp,
                                        onClick = {
                                            fullscreenViewerUri = selectedLocalUri?.toString() ?: sampleImageUrl
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (selectedLocalUri != null) {
                                        AsyncImage(
                                            model = selectedLocalUri,
                                            contentDescription = "Local Image Preview",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 160.dp, max = 360.dp)
                                                .clickable {
                                                    fullscreenViewerUri = selectedLocalUri.toString()
                                                }
                                        )
                                    }

                                    if (isUploadingImage) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.65f),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(24.dp)) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                    CircularProgressIndicator(color = VaultPrimary, modifier = Modifier.size(28.dp))
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Text(
                                                        "Uploading to ImageKit via Cloudflare Worker...",
                                                        color = Color.White,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = workerUrl,
                                onValueChange = {
                                    workerUrl = it
                                    ImageKitUploadService.setWorkerUrl(context, it)
                                },
                                label = { Text("Cloudflare Worker URL (*.workers.dev)") },
                                placeholder = { Text("https://your-worker.workers.dev") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = VaultSecondary,
                                    unfocusedBorderColor = VaultCardBorder,
                                    focusedTextColor = VaultTextPrimary,
                                    unfocusedTextColor = VaultTextPrimary
                                )
                            )

                            uploadErrorMessage?.let { err ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Upload note: $err",
                                    color = VaultAccentRed,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = sampleImageUrl,
                        onValueChange = { sampleImageUrl = it },
                        label = { Text("ImageKit Public URL (Stored in Firestore)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VaultPrimary,
                            unfocusedBorderColor = VaultCardBorder,
                            focusedTextColor = VaultTextPrimary,
                            unfocusedTextColor = VaultTextPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text("Full Prompt Text") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            showPromptDialog = false
                            editingPrompt = null
                        }) {
                            Text("Cancel", color = VaultTextSecondary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (title.isBlank() || promptText.isBlank()) {
                                    Toast.makeText(context, "Please fill title and prompt", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                if (editingPrompt != null) {
                                    repository.updatePromptSync(
                                        editingPrompt!!.copy(
                                            title = title,
                                            promptText = promptText,
                                            category = category,
                                            sampleImageUrl = sampleImageUrl,
                                            imageKitFileId = imageKitFileId,
                                            targetModel = targetModel
                                        )
                                    )
                                    Toast.makeText(context, "Prompt updated in Firestore & ImageKit", Toast.LENGTH_SHORT).show()
                                } else {
                                    repository.addPromptSync(
                                        title = title,
                                        promptText = promptText,
                                        category = category,
                                        sampleImageUrl = sampleImageUrl,
                                        imageKitFileId = imageKitFileId,
                                        targetModel = targetModel
                                    )
                                    Toast.makeText(context, "Prompt & Image published to Firestore & ImageKit!", Toast.LENGTH_SHORT).show()
                                }
                                showPromptDialog = false
                                editingPrompt = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = VaultPrimary)
                        ) {
                            Text("Save to Firestore", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // Dual Deletion Dialog (Firestore Prompt + ImageKit Image)
    if (promptToDelete != null) {
        val targetPrompt = promptToDelete!!
        val hasImageKit = targetPrompt.sampleImageUrl.contains("imagekit.io") || targetPrompt.imageKitFileId.isNotBlank()

        AlertDialog(
            onDismissRequest = {
                if (!isDeletingPrompt) promptToDelete = null
            },
            containerColor = VaultSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = VaultAccentRed,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Delete Prompt & Image", color = VaultTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete \"${targetPrompt.title}\"?",
                        color = VaultTextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = VaultSurfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = VaultAccentGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Firestore Document will be deleted", color = VaultTextPrimary, fontSize = 12.sp)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (hasImageKit) Icons.Default.CheckCircle else Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = if (hasImageKit) VaultAccentGreen else VaultTextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (hasImageKit) "ImageKit image will be permanently removed" else "No ImageKit image attached",
                                    color = if (hasImageKit) VaultTextPrimary else VaultTextMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    if (isDeletingPrompt) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = VaultAccentRed,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Deleting from Firestore & ImageKit...", color = VaultTextSecondary, fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        try {
                            val promptItemToDelete = targetPrompt
                            // Clear dialog target prompt immediately so UI never re-renders dialog referencing deleted document
                            promptToDelete = null
                            isDeletingPrompt = true

                            repository.deletePromptWithImageSync(context, promptItemToDelete) { firestoreSuccess, imageErr ->
                                try {
                                    isDeletingPrompt = false
                                    Toast.makeText(context, "Prompt deleted", Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    android.util.Log.e("AdminScreen", "Error handling delete completion: ${e.message}")
                                }
                            }
                        } catch (e: Exception) {
                            isDeletingPrompt = false
                            promptToDelete = null
                            android.util.Log.e("AdminScreen", "Error initiating delete: ${e.message}")
                            Toast.makeText(context, "Failed to delete prompt: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !isDeletingPrompt,
                    colors = ButtonDefaults.buttonColors(containerColor = VaultAccentRed)
                ) {
                    Text("Delete Both", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { promptToDelete = null },
                    enabled = !isDeletingPrompt
                ) {
                    Text("Cancel", color = VaultTextSecondary)
                }
            }
        )
    }

    val promptToView = fullscreenViewerPrompt
    if (promptToView != null) {
        FullscreenImageViewer(
            imageModel = promptToView.sampleImageUrl.takeIf { it.isNotBlank() },
            drawableRes = promptToView.localDrawableRes,
            contentDescription = promptToView.title,
            onDismiss = { fullscreenViewerPrompt = null }
        )
    }

    if (fullscreenViewerUri != null) {
        FullscreenImageViewer(
            imageModel = fullscreenViewerUri,
            contentDescription = "Full Size Preview",
            onDismiss = { fullscreenViewerUri = null }
        )
    }
}
