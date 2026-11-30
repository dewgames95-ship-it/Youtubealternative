package com.dew.ytclone.ui.screens.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.ui.theme.YT

/** Centered "sign in" message with a button (Subscriptions tab / Notifications). */
@Composable
fun SignInPrompt(message: String, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = YT.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onSignIn, shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = YT.Blue, contentColor = YT.Bg),
        ) { Text("Sign in", fontWeight = FontWeight.Medium) }
    }
}
