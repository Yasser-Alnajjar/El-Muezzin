package com.muezzin.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.Fmt
import com.muezzin.app.ReleaseNotes

// Release-notes cards shared by the Updates page of both builds (GitHub and Google Play).

/** "What's new": the notes of the installed release (bundled, offline). */
@Composable
internal fun ReleaseHistory(releases: List<ReleaseNotes>) {
    SectionLabel("ما الجديد")
    if (releases.isEmpty()) {
        Text("لا توجد ملاحظات إصدار لهذه النسخة.", fontSize = 14.sp, color = P.muted)
        return
    }
    releases.forEachIndexed { i, r -> ReleaseCard(r, latest = i == 0) }
}

@Composable
internal fun ReleaseCard(r: ReleaseNotes, latest: Boolean, badge: String = "الأحدث") {
    // The latest release starts open; older ones are collapsed but one tap away
    var open by remember(r.versionCode) { mutableStateOf(latest) }
    Panel(
        modifier = Modifier
            .then(if (latest) Modifier.border(BorderStroke(1.5.dp, P.accent), RoundedCornerShape(20.dp)) else Modifier)
            .clickable { open = !open },
        color = if (latest) P.card else P.card2,
        gap = 10.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الإصدار ${Fmt.ar(r.versionName)}", fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = if (latest) P.accentText else P.text)
                    if (latest) Text(badge, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = P.on,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(P.accent).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Text(Fmt.greg(r.localDate), fontSize = 12.sp, color = P.muted)
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = P.muted)
        }
        if (open) {
            ChangeGroup("مميزات جديدة", Icons.Filled.AutoAwesome, r.features)
            ChangeGroup("تحسينات", Icons.Filled.Tune, r.improvements)
            ChangeGroup("إصلاحات", Icons.Filled.BugReport, r.fixes)
        }
    }
}

@Composable
internal fun ChangeGroup(title: String, icon: ImageVector, items: List<String>) {
    if (items.isEmpty()) return
    HorizontalDivider(color = P.line)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = P.accentText, modifier = Modifier.size(18.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = P.accentText)
    }
    items.forEach { Text("• $it", fontSize = 14.sp, lineHeight = 22.sp) }
}
