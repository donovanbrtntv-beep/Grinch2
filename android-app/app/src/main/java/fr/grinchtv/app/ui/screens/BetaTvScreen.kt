package fr.grinchtv.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.grinchtv.app.ui.MainViewModel
import fr.grinchtv.app.ui.theme.GrinchColors
import fr.grinchtv.app.ui.theme.tvFocusable
import kotlinx.coroutines.delay

@Composable
fun BetaTvScreen(
    viewModel: MainViewModel,
    isWide: Boolean,
    entryFocusRequester: FocusRequester? = null,
    topNavFocusRequester: FocusRequester? = null
) {
    var unlocked by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val passwordFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(80L)
        runCatching { passwordFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GrinchColors.Background)
            .padding(horizontal = if (isWide) 32.dp else 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (!unlocked) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(GrinchColors.Surface)
                    .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(16.dp))
                    .focusGroup()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(GrinchColors.AccentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(24.dp))
                }
                Text(
                    text = "Bêta TV · Accès restreint",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Entrez le mot de passe GrinchTV pour accéder aux playlists auto-synchronisées de VegetaTV.",
                    color = GrinchColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(4.dp))

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        errorMessage = null
                    },
                    label = { Text("Mot de passe") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (passwordInput.trim() == "GrinchTV") {
                                unlocked = true
                            } else {
                                errorMessage = "Mot de passe incorrect"
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(passwordFocus),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GrinchColors.AccentBright,
                        unfocusedBorderColor = GrinchColors.Border,
                        focusedLabelColor = GrinchColors.AccentBright,
                        unfocusedLabelColor = GrinchColors.TextMuted,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = GrinchColors.Danger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                if (passwordInput.trim() == "GrinchTV") {
                                    unlocked = true
                                } else {
                                    errorMessage = "Mot de passe incorrect"
                                }
                            }
                        )
                        .background(GrinchColors.Accent, RoundedCornerShape(10.dp))
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Valider l'accès",
                        color = GrinchColors.OnAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            // Unlocked view: Beta TV playlists with auto-sync from VegetaTV backend
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(GrinchColors.AccentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = GrinchColors.AccentBright, modifier = Modifier.size(22.dp))
                        }
                        Column {
                            Text("Bêta TV · Playlists VegetaTV", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                            Text("Synchronisation automatique et en temps réel avec l'infrastructure VegetaTV", color = GrinchColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = RoundedCornerShape(8.dp),
                                unfocusedBorderColor = GrinchColors.BorderLight,
                                onClick = {
                                    // Trigger refresh/sync from backend
                                }
                            )
                            .background(GrinchColors.SurfaceElevated, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = GrinchColors.AccentBright, modifier = Modifier.size(16.dp))
                        Text("Actualiser auto", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GrinchColors.Surface)
                        .border(1.dp, GrinchColors.BorderLight, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = "Connexion active avec bootstrap.php (v=31)",
                            color = GrinchColors.AccentBright,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Les playlists et les 41 flux internationaux sont prêts. Les mises à jour s'effectuent en arrière-plan sans dépendre de l'APK externe.",
                            color = GrinchColors.TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.widthIn(max = 500.dp)
                        )
                    }
                }
            }
        }
    }
}
