package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.KarnatakaGoldSecondary
import com.example.ui.theme.KarnatakaRedPrimary
import com.example.ui.theme.TransitGreenTertiary

enum class DriverButtonVariant {
    PRIMARY_RED,
    SECONDARY_GOLD,
    SUCCESS_GREEN,
    OUTLINED
}

@Composable
fun DriverButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: DriverButtonVariant = DriverButtonVariant.PRIMARY_RED,
    enabled: Boolean = true,
    testTag: String = "driver_button",
    subtitle: String? = null
) {
    val shape = RoundedCornerShape(16.dp)

    if (variant == DriverButtonVariant.OUTLINED) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .testTag(testTag),
            enabled = enabled,
            shape = shape,
            border = BorderStroke(2.dp, KarnatakaRedPrimary)
        ) {
            ButtonContent(
                text = text,
                subtitle = subtitle,
                icon = icon,
                textColor = KarnatakaRedPrimary
            )
        }
    } else {
        val containerColor = when (variant) {
            DriverButtonVariant.PRIMARY_RED -> KarnatakaRedPrimary
            DriverButtonVariant.SECONDARY_GOLD -> KarnatakaGoldSecondary
            DriverButtonVariant.SUCCESS_GREEN -> TransitGreenTertiary
            DriverButtonVariant.OUTLINED -> Color.Transparent
        }

        Button(
            onClick = onClick,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .testTag(testTag),
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(
                containerColor = containerColor,
                contentColor = Color.White,
                disabledContainerColor = Color.Gray.copy(alpha = 0.3f),
                disabledContentColor = Color.DarkGray
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp, pressedElevation = 8.dp)
        ) {
            ButtonContent(
                text = text,
                subtitle = subtitle,
                icon = icon,
                textColor = Color.White
            )
        }
    }
}

@Composable
private fun ButtonContent(
    text: String,
    subtitle: String?,
    icon: ImageVector?,
    textColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
                tint = textColor
            )
            Spacer(modifier = Modifier.width(12.dp))
        }

        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = text,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                textAlign = TextAlign.Center
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = textColor.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
