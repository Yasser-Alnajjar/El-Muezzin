package com.muezzin.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.Fmt
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import kotlinx.coroutines.delay

/** Data for the "About" page. Edit or add here. */
private const val DEVELOPER_NAME = "ياسر النجار"

/** InstaPay account for optional support; the link opens the transfer directly. */
const val INSTAPAY_HANDLE = "yasseralnajjar26@instapay"
const val INSTAPAY_LINK = "https://ipn.eg/S/yasseralnajjar26/instapay/0wjdLi"

private enum class LinkKind { WEB, FACEBOOK, LINKEDIN, MAIL }

private data class AboutLink(val label: String, val url: String, val kind: LinkKind)

/** Links (website, accounts...). Each link opens when the user taps it. */
private val LINKS = listOf(
    AboutLink("الموقع الخاص بي", "https://yasseralnajjar.vercel.app/", LinkKind.WEB),
    AboutLink("فيسبوك", "https://www.facebook.com/yasseralnajjar23", LinkKind.FACEBOOK),
    AboutLink("لينكدإن", "https://www.linkedin.com/in/yasser-alnajjar-dev", LinkKind.LINKEDIN),
    AboutLink("البريد الإلكتروني", "mailto:yasseralnajjar72@gmail.com", LinkKind.MAIL),
)

@Composable
fun AboutPage(back: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember(ctx) {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PageHeader("حول", onBack = back)

        Panel(gap = 4.dp) {
            Text("المؤذن", fontSize = 44.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = P.accentText)
            Text("مواقيت الصلاة والأذان والقبلة", fontSize = 14.sp, color = P.muted)
            if (version.isNotEmpty()) Text("الإصدار ${Fmt.ar(version)}", fontSize = 12.sp, color = P.muted,
                modifier = Modifier.padding(top = 6.dp))
        }

        Panel(gap = 8.dp) {
            SectionLabel("لله")
           Text(
                "المؤذن معمول لله وحده. مفيهوش إعلانات، ومش ناوي يكون فيه أي مصدر ربح من التطبيق، لا دلوقتي ولا بعدين. أي دعم بيتم تقديمه بيساعد في تغطية تكاليف استمراره. كله لله.",
                fontSize = 16.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "التطبيق بيشتغل من غير إنترنت. الإنترنت بيتستخدم بس للتحقق من التحديثات وتحميلها، ومفيهوش تتبع ولا جمع بيانات.",
                fontSize = 13.sp, lineHeight = 21.sp, color = P.muted
            )
        }

        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("عن المطوّر")
                Text(DEVELOPER_NAME, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                Text("مطوّر التطبيق", fontSize = 13.sp, color = P.muted)
            }
            LINKS.forEach { l ->
                HorizontalDivider(color = P.line)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url))) } }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinkBadge(l.kind)
                    Spacer(Modifier.width(12.dp))
                    Text(l.label, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Filled.OpenInNew, null, Modifier.size(20.dp), tint = P.accentText)
                }
            }
        }
    }
}

@Composable
fun SupportPage(back: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) { delay(2500); copied = false }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PageHeader("الدعم والمساهمة", onBack = back)

        // Hero
        Column(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(P.card2), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.VolunteerActivism, null, Modifier.size(34.dp), tint = P.accentText)
            }
            Text("كن شريكًا في الأجر", fontSize = 24.sp, lineHeight = 34.sp, fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold, color = P.accentText, textAlign = TextAlign.Center)
            Text("بدعمك نقدر نستمر في تقديم المؤذن مجانًا للجميع", fontSize = 15.sp, lineHeight = 25.sp,
                color = P.muted, textAlign = TextAlign.Center)
        }

        // Support info
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            SupportInfoRow(Icons.Filled.Favorite, "المؤذن معمول لله وحده",
                "المؤذن معمول لله وحده، وهيفضل مجانيًا وبدون إعلانات.")
            HorizontalDivider(color = P.line, modifier = Modifier.padding(horizontal = 16.dp))
            SupportInfoRow(Icons.Filled.Storefront, "ليه الدعم؟",
                "لكن استمرار التطبيق مش بدون تكلفة؛ فيه مصاريف نشر على Google Play، وصيانة وتحديثات دورية.")
            HorizontalDivider(color = P.line, modifier = Modifier.padding(horizontal = 16.dp))
            SupportInfoRow(Icons.Filled.VolunteerActivism, "ساهم باللي تقدر عليه",
                "لو التطبيق بيفيدك وحابب تساعد في استمرار وجوده وتطويره، تقدر تساهم بدعم اختياري يساعد في تغطية المصاريف دي.")
        }

        // Nature of the support
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(P.okBg).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.VerifiedUser, null, Modifier.size(26.dp), tint = P.ok)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("دعمك مش مقابل خدمة", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("مش اشتراك، ومش مصدر ربح. هو مجرد مساهمة تساعدنا نكمل.", fontSize = 14.sp, lineHeight = 23.sp)
            }
        }

        // InstaPay
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card)
                .border(1.5.dp, P.accent, RoundedCornerShape(24.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(P.card2), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.AccountBalanceWallet, null, Modifier.size(24.dp), tint = P.accentText)
                }
                Column {
                    Text("ادعم استمرار المؤذن", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("مساهمة اختيارية عبر InstaPay", fontSize = 14.sp, color = P.muted)
                }
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(P.card2).padding(vertical = 14.dp, horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(INSTAPAY_HANDLE, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.accentText,
                    textAlign = TextAlign.Center, style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr),
                    modifier = Modifier.semantics { contentDescription = "حساب InstaPay $INSTAPAY_HANDLE" })
            }
            Button(
                onClick = { clipboard.setText(AnnotatedString(INSTAPAY_HANDLE)); copied = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (copied) P.ok else P.accent,
                    contentColor = if (copied) P.bg else P.on
                )
            ) {
                Icon(if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (copied) "تم نسخ بيانات الدفع" else "نسخ بيانات الدفع", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            OutlineButton("فتح InstaPay") {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(INSTAPAY_LINK))) }
            }
        }

        Text("شكرًا لكل من ساهم أو شارك التطبيق مع غيره", fontSize = 14.sp, lineHeight = 23.sp,
            color = P.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
    }
}

@Composable
private fun SupportInfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(P.card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = P.accentText)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(body, fontSize = 14.sp, lineHeight = 24.sp, color = P.muted)
        }
    }
}

/** Link icon: Facebook and LinkedIn in their brand colors, the rest in the app color. */
@Composable
private fun LinkBadge(kind: LinkKind) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    when (kind) {
        LinkKind.FACEBOOK -> Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1877F2)), contentAlignment = Alignment.BottomCenter) {
            Text("f", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 34.sp,
                fontFamily = FontFamily.SansSerif, modifier = Modifier.padding(end = 1.dp))
        }
        LinkKind.LINKEDIN -> Box(Modifier.size(40.dp).clip(shape).background(Color(0xFF0A66C2)), contentAlignment = Alignment.Center) {
            Text("in", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = FontFamily.SansSerif)
        }
        LinkKind.WEB -> Box(Modifier.size(40.dp).clip(shape).background(P.card2), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Language, null, Modifier.size(22.dp), tint = P.accentText)
        }
        LinkKind.MAIL -> Box(Modifier.size(40.dp).clip(shape).background(P.card2), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Email, null, Modifier.size(22.dp), tint = P.accentText)
        }
    }
}
