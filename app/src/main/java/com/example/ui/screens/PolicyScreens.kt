package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdMobManager
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val activity = remember(context) { AdMobManager.findActivity(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Privacy Policy", fontWeight = FontWeight.Bold) },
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
                .padding(bottom = 40.dp)
        ) {
            // Header Card
            Surface(
                color = VaultSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VaultCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(VaultPrimary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Security,
                                contentDescription = null,
                                tint = VaultPrimaryLight,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Odin Prompt Privacy Policy",
                                color = VaultTextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Last updated: September 28, 2026",
                                color = VaultTertiary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Official Web Version",
                            color = VaultTextSecondary,
                            fontSize = 12.sp
                        )
                        TextButton(
                            onClick = {
                                try {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://ffyy759.github.io/odin-prompt-legal/privacy-policy.html")
                                    )
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "No browser found to open link", Toast.LENGTH_SHORT).show()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInBrowser,
                                contentDescription = null,
                                tint = VaultSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "View online version",
                                color = VaultSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Developer & Application Identity
            Surface(
                color = VaultSurfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VaultCardBorder.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Application: Odin Prompt",
                        color = VaultTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Developer / Publisher: Arman Singh",
                        color = VaultTextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Support & Privacy Email: singharman57863@gmail.com",
                        color = VaultSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Main Content Card
            Surface(
                color = VaultSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VaultCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    PolicySectionItem(
                        icon = Icons.Outlined.Info,
                        title = "Overview & Privacy Philosophy",
                        content = "Odin Prompt is committed to protecting your privacy. We design our software on a privacy-first foundation: we do not collect your personal name, physical address, email address, contact list, location, microphone audio, or camera feed. Regular use of Odin Prompt does not require account registration."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Fingerprint,
                        title = "1. Anonymous Firebase Authentication & Rate Limiting",
                        content = "No Account Creation: Odin Prompt does not feature user account registration, login credentials, or user profile creation. When you launch Odin Prompt, the app signs in silently using Firebase Anonymous Authentication. This generates a random, pseudonymized identifier (UID). No personal details (such as email or name) are linked to this ID.\n\nPurpose: To cryptographically authenticate your requests to our secure Cloudflare Worker proxy and enforce fair-use rate limits (1 image-to-prompt generation per rolling 24 hours). Rate-limit counters are keyed solely to this random UID in temporary server cache with an expiration of 48 hours. No user profile or personal information is saved in Firebase Firestore. Users may request manual deletion of any temporary server rate-limit records at any time by emailing singharman57863@gmail.com."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.ImageSearch,
                        title = "2. Image to Prompt & Google Gemini AI Processing (Third-Party Disclosure)",
                        content = "When you use the 'Image to Prompt' feature, the image you choose via the system Android Photo Picker is converted in memory on your device into a secure payload and transmitted via our Cloudflare Worker proxy directly to the Google Generative Language (Gemini) API to reverse-engineer aesthetic prompt descriptions (lighting, camera style, artist influence, keywords).\n\n• Google Gemini API Terms & AI Training: Our application utilizes Google's unpaid Gemini API quota. Under Google's Gemini API Additional Terms of Service (https://ai.google.dev/gemini-api/terms), for unpaid services, Google may use submitted content (your uploaded images and generated prompts) and machine-generated responses to train, tune, and improve Google products, technologies, and services. Furthermore, trained human reviewers may read, annotate, and process your submitted content in a manner disconnected from our account and API keys.\n• Not Ephemeral on Google's Infrastructure: Processing is NOT ephemeral on Google's end; Google may retain and process submitted data in accordance with Google's Privacy Policy and Gemini API Terms.\n• Advisory Against Sensitive Photos: We strongly advise and warn users NOT to upload personal, private, sensitive, confidential, or intimate photos, or any images containing identifiable personal information.\n• Cloudflare Worker Proxy: Our Cloudflare Worker acts strictly as a secure relay (transiting data in memory over encrypted HTTPS) and does not store, archive, or log user images, photos, or prompts in databases, filesystems, or Cloudflare KV storage."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Smartphone,
                        title = "3. On-Device Local Data Storage",
                        content = "Your personal creative activity remains strictly on your device. The following items are stored exclusively in private local storage (Android SharedPreferences and local application directory):\n\n• Bookmarked prompts\n• Private Image-to-Prompt generation history and local thumbnail previews\n• 12-hour prompt unlock timers\n\nThis data is never transmitted to, uploaded to, or synchronized with external servers or cloud databases."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.CloudDone,
                        title = "4. ImageKit Media Storage (Admin Catalog Only)",
                        content = "Odin Prompt utilizes ImageKit.io as a Content Delivery Network (CDN) solely to host sample inspiration artwork curated and uploaded by our administrators for the public prompt catalog. No end-user photos, images, or personal files are ever uploaded to or stored on ImageKit."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Campaign,
                        title = "5. Advertising (Google AdMob) & User Consent (UMP / GDPR)",
                        content = "Users may choose to watch rewarded video ads to unlock curated prompts for 12 hours. Advertising is provided by Google AdMob.\n\n• Information Processed: Google AdMob and its advertising partners may collect device identifiers (such as Google Advertising ID / GAID), IP address, coarse network information, and app diagnostic logs to serve ads, prevent fraud, and report ad performance.\n• European Economic Area (EEA), UK & Switzerland: We implement Google's User Messaging Platform (UMP) SDK to collect and respect user consent for personalized and non-personalized advertising under GDPR and UK GDPR regulations. You can review or revoke your consent preferences at any time using the Privacy Settings button below."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Payment,
                        title = "6. Subscriptions & Billing Status",
                        content = "Odin Prompt is currently 100% free to access with optional rewarded ads. Odin Prompt does not process credit card, debit card, or bank account payments, nor do we collect or store any financial data.\n\nIf official paid subscription features are launched in the future, all subscription purchases will be managed exclusively through Google Play In-App Billing and will be subject to Google Play's Terms of Service and Privacy Policy."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.ChildCare,
                        title = "7. Children's Privacy (Target Audience 18+)",
                        content = "Odin Prompt is intended strictly for users aged 18 years and older. The application is not directed toward children, and we do not knowingly collect personal identifiable information from anyone under the age of 18. If you believe that an individual under 18 has used the application or provided any information, please contact us immediately at singharman57863@gmail.com so we can promptly delete such information."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.DeleteOutline,
                        title = "8. User Rights & Data Deletion",
                        content = "No User Accounts to Delete: Because Odin Prompt does not feature user account registration or user profiles, there is no persistent user account to delete. You have complete control over your data:\n\n• In-App Deletion: You can delete individual generation records or wipe your entire local history directly inside the Image to Prompt screen.\n• Complete App Reset: You can clear all data instantly by opening Android Settings > Apps > Odin Prompt > Storage > Clear Storage / Clear Data.\n• Server-Side Rate-Limit Records: Temporary anonymous UID rate-limit counters automatically expire from server cache after 48 hours. You may contact singharman57863@gmail.com at any time to request immediate manual deletion of any server-side anonymous UID/rate records.\n• Third-Party AI Data (Google): Photos and prompts transmitted to the Google Gemini API unpaid tier are retained and processed by Google under Google's terms (https://ai.google.dev/gemini-api/terms). Because Google disconnects this data from our application's account and API keys, Odin Prompt cannot directly view, retrieve, or delete data previously ingested by Google."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.MailOutline,
                        title = "9. Contact Us",
                        content = "For questions, concerns, or inquiries regarding this Privacy Policy, please contact our support team:\n\nDeveloper Support Email: singharman57863@gmail.com\nApplication Name: Odin Prompt"
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Privacy Options / Consent Management button for AdMob UMP (EEA / UK)
                    if (activity != null) {
                        OutlinedButton(
                            onClick = {
                                AdMobManager.showPrivacyOptionsForm(activity) {
                                    Toast.makeText(context, "Privacy preferences updated", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, VaultTertiary)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                tint = VaultTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Ad Privacy & Consent Settings (EEA / UK)",
                                color = VaultTertiary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Email support button
                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:singharman57863@gmail.com")
                                putExtra(Intent.EXTRA_SUBJECT, "Odin Prompt Privacy Inquiry")
                            }
                            try {
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Contact: singharman57863@gmail.com", Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VaultPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(imageVector = Icons.Default.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Contact Privacy Team", fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Public Online URL Display
                    Surface(
                        color = VaultSurfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VaultCardBorder.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Public,
                                    contentDescription = null,
                                    tint = VaultSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Public Web URL",
                                    color = VaultTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "https://ffyy759.github.io/odin-prompt-legal/privacy-policy.html",
                                color = VaultSecondary,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermsOfServiceScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Terms of Service", fontWeight = FontWeight.Bold) },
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
                .padding(bottom = 40.dp)
        ) {
            // Header Card
            Surface(
                color = VaultSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VaultCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(VaultTertiary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Gavel,
                                contentDescription = null,
                                tint = VaultTertiary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Odin Prompt Terms of Service",
                                color = VaultTextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Effective Date: September 28, 2026",
                                color = VaultTertiary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Official Web Version",
                            color = VaultTextSecondary,
                            fontSize = 12.sp
                        )
                        TextButton(
                            onClick = {
                                try {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://ffyy759.github.io/odin-prompt-legal/terms.html")
                                    )
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    Toast.makeText(context, "No browser found to open link", Toast.LENGTH_SHORT).show()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInBrowser,
                                contentDescription = null,
                                tint = VaultTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "View online version",
                                color = VaultTertiary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Developer & Application Identity
            Surface(
                color = VaultSurfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VaultCardBorder.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Application: Odin Prompt",
                        color = VaultTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Developer / Publisher: Arman Singh",
                        color = VaultTextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Support Email: singharman57863@gmail.com",
                        color = VaultSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Main Content Card
            Surface(
                color = VaultSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VaultCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    PolicySectionItem(
                        icon = Icons.Outlined.AssignmentTurnedIn,
                        title = "1. Agreement to Terms & Eligibility (18+)",
                        content = "By downloading, accessing, or using Odin Prompt ('the App'), you confirm that you are at least 18 years of age and agree to be bound by these Terms of Service. Odin Prompt is intended strictly for users aged 18 years and older and is not directed at children. If you are under 18 years of age or do not agree to these terms, please do not use the application."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Block,
                        title = "2. Prohibited Content & Acceptable Use",
                        content = "You agree not to upload, transmit, or reverse-engineer images that are illegal, sexually explicit, promote violence or hatred, or infringe upon third-party intellectual property, privacy, or proprietary rights. You are solely responsible for ensuring you have lawful authorization to process images with AI models.\n\n• Sensitive Photos Warning: Images submitted to Image to Prompt are processed by Google's unpaid Gemini API tier where Google and its human reviewers may review submitted data for model training. You agree NOT to submit sensitive, intimate, private, confidential, or personally identifying photographs."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Shield,
                        title = "3. Abuse & Rate Limit Enforcement",
                        content = "We reserve the right to block, throttle, or restrict access from devices or users that engage in automated scraping, abuse of API quotas, reverse-engineering of the application, circumvention of rewarded ads, or malicious activities."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Info,
                        title = "4. AI Generation & Third-Party Gemini Disclaimer",
                        content = "All prompts, descriptive tags, and keywords generated by Odin Prompt are provided 'as is' for creative and inspirational purposes. Prompts are generated by Google's Generative Language (Gemini) API under Google's Gemini API Additional Terms (https://ai.google.dev/gemini-api/terms). We do not guarantee that prompts will generate exact visual copies or error-free outputs in external generative image engines (such as Midjourney, FLUX.1, or DALL-E)."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.Payment,
                        title = "5. Subscriptions & Future Purchases",
                        content = "Any future paid subscription tiers will be billed and managed directly through Google Play Store In-App Billing in compliance with Google Play Developer Policies. Cancellation or renewal management can be performed directly through your Google Play account settings."
                    )

                    HorizontalDivider(color = VaultCardBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))

                    PolicySectionItem(
                        icon = Icons.Outlined.SupportAgent,
                        title = "6. Contact & Support",
                        content = "For support inquiries, legal notices, or questions regarding these Terms, contact:\n\nDeveloper / Publisher: Arman Singh\nSupport Email: singharman57863@gmail.com\nApplication Name: Odin Prompt"
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/account/subscriptions")
                            )
                            try {
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Manage subscriptions via Google Play Store", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VaultTertiary,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(imageVector = Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Manage Google Play Subscriptions", fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Public Online URL Display
                    Surface(
                        color = VaultSurfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VaultCardBorder.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Public,
                                    contentDescription = null,
                                    tint = VaultTertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Public Web URL",
                                    color = VaultTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "https://ffyy759.github.io/odin-prompt-legal/terms.html",
                                color = VaultTertiary,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PolicySectionItem(
    icon: ImageVector,
    title: String,
    content: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VaultSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                color = VaultTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = content,
            color = VaultTextSecondary,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
}
