package vet.buffalo.scanner.animalInfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.KeyboardReturn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.ui.theme.Primary

enum class KeyboardMode { ALPHA, NUMERIC }

@Composable
fun CustomKeyboard(
    visible: Boolean,
    mode: KeyboardMode,
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shadowElevation = 12.dp,
            color = Color(0xFFECEFF1)
        ) {
            when (mode) {
                KeyboardMode.ALPHA -> AlphanumericKeyboard(onKeyPress, onBackspace, onDone)
                KeyboardMode.NUMERIC -> NumericKeyboard(onKeyPress, onBackspace, onDone)
            }
        }
    }
}

@Composable
private fun AlphanumericKeyboard(
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onDone: () -> Unit
) {
    var showNumbers by remember { mutableStateOf(false) }

    val letterRows = listOf(
        listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
        listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
        listOf("Z", "X", "C", "V", "B", "N", "M")
    )
    val numberRow = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showNumbers) {
            KeyRow(keys = numberRow, onKeyPress = onKeyPress)
        }

        letterRows.forEachIndexed { index, row ->
            if (index == 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ActionKey(
                        label = if (showNumbers) "ABC" else "123",
                        modifier = Modifier.weight(1.3f),
                        color = Color(0xFFB0BEC5),
                        onClick = { showNumbers = !showNumbers }
                    )
                    row.forEach { key ->
                        KeyButton(
                            label = key,
                            modifier = Modifier.weight(1f),
                            onClick = { onKeyPress(key) }
                        )
                    }
                    BackspaceKey(
                        modifier = Modifier.weight(1.3f),
                        onClick = onBackspace
                    )
                }
            } else {
                KeyRow(keys = row, onKeyPress = onKeyPress)
            }
        }

        // Bottom row: space + done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionKey(
                label = "-",
                modifier = Modifier.weight(1f),
                color = Color.White,
                onClick = { onKeyPress("-") }
            )
            KeyButton(
                label = "Space",
                modifier = Modifier.weight(4f),
                onClick = { onKeyPress(" ") }
            )
            DoneKey(
                modifier = Modifier.weight(1.5f),
                onClick = onDone
            )
        }
    }
}

@Composable
private fun NumericKeyboard(
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onDone: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { key ->
                    NumericKey(
                        label = key,
                        modifier = Modifier.weight(1f),
                        onClick = { onKeyPress(key) }
                    )
                }
            }
        }
        // Bottom row: dot, 0, backspace
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NumericKey(
                label = ".",
                modifier = Modifier.weight(1f),
                onClick = { onKeyPress(".") }
            )
            NumericKey(
                label = "0",
                modifier = Modifier.weight(1f),
                onClick = { onKeyPress("0") }
            )
            BackspaceKey(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                color = Color(0xFFB0BEC5),
                onClick = onBackspace
            )
        }
        // Done button full width
        DoneKey(
            modifier = Modifier.fillMaxWidth(),
            onClick = onDone
        )
    }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    onKeyPress: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        keys.forEach { key ->
            KeyButton(
                label = key,
                modifier = Modifier.weight(1f),
                onClick = { onKeyPress(key) }
            )
        }
    }
}

@Composable
private fun KeyButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = if (label == "Space") 13.sp else 16.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF212121)
        )
    }
}

@Composable
private fun NumericKey(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF212121)
        )
    }
}

@Composable
private fun ActionKey(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFB0BEC5),
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF424242)
        )
    }
}

@Composable
private fun BackspaceKey(
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFB0BEC5),
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.AutoMirrored.Filled.Backspace,
            contentDescription = "Backspace",
            tint = Color(0xFF424242),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun DoneKey(
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.KeyboardReturn,
            contentDescription = "Done",
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}
