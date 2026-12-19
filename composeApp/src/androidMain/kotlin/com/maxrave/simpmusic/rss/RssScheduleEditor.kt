package com.maxrave.simpmusic.rss

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.delete
import simpmusic.composeapp.generated.resources.rss_add_window
import simpmusic.composeapp.generated.resources.rss_auto_check
import simpmusic.composeapp.generated.resources.rss_auto_check_days
import simpmusic.composeapp.generated.resources.rss_auto_check_hours
import simpmusic.composeapp.generated.resources.rss_auto_check_off
import simpmusic.composeapp.generated.resources.rss_notify_new
import simpmusic.composeapp.generated.resources.rss_time_windows
import simpmusic.composeapp.generated.resources.rss_window_any
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.SimpIcons
import org.jetbrains.compose.resources.stringResource
import java.text.DateFormatSymbols
import java.util.Calendar

private val IntervalOptions = listOf(0, 1, 2, 3, 6, 12, 24, 48, 72, 168)

private val WeekOrder =
    listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY)

@Composable
private fun intervalLabel(hours: Int) =
    when {
        hours <= 0 -> stringResource(Res.string.rss_auto_check_off)
        hours % 24 == 0 -> stringResource(Res.string.rss_auto_check_days, hours / 24)
        else -> stringResource(Res.string.rss_auto_check_hours, hours)
    }

@Composable
fun RssScheduleEditor(
    schedule: RssSchedule,
    onChange: (RssSchedule) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var intervalMenu by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.rss_auto_check), Modifier.weight(1f))
            Box {
                OutlinedButton(onClick = { intervalMenu = true }) { Text(intervalLabel(schedule.intervalHours)) }
                DropdownMenu(expanded = intervalMenu, onDismissRequest = { intervalMenu = false }) {
                    IntervalOptions.forEach { hours ->
                        DropdownMenuItem(
                            text = { Text(intervalLabel(hours)) },
                            onClick = {
                                onChange(schedule.copy(intervalHours = hours))
                                intervalMenu = false
                            },
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.rss_notify_new), Modifier.weight(1f))
            val context = LocalContext.current
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            Switch(
                checked = schedule.notify,
                onCheckedChange = {
                    if (it && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    onChange(schedule.copy(notify = it))
                },
            )
        }

        Text(stringResource(Res.string.rss_time_windows), style = MaterialTheme.typography.titleSmall)
        if (schedule.rules.isEmpty()) {
            Text(
                stringResource(Res.string.rss_window_any),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        schedule.rules.forEachIndexed { index, rule ->
            RuleEditor(
                rule = rule,
                onChange = { updated -> onChange(schedule.copy(rules = schedule.rules.toMutableList().apply { set(index, updated) })) },
                onRemove = { onChange(schedule.copy(rules = schedule.rules.toMutableList().apply { removeAt(index) })) },
            )
        }
        TextButton(onClick = {
            // First window covers weekday evenings, the next weekend daytime: the common split.
            val default =
                if (schedule.rules.isEmpty()) RssRule(WeekOrder.take(5).toSet(), 17, 23) else RssRule(WeekOrder.drop(5).toSet(), 9, 15)
            // A window does nothing while auto-check is off, so adding one switches it on (hourly).
            onChange(schedule.copy(intervalHours = schedule.intervalHours.takeIf { it > 0 } ?: 1, rules = schedule.rules + default))
        }) {
            Text(stringResource(Res.string.rss_add_window))
        }
    }
}

@Composable
private fun RuleEditor(
    rule: RssRule,
    onChange: (RssRule) -> Unit,
    onRemove: () -> Unit,
) {
    val dayNames = remember { DateFormatSymbols.getInstance().shortWeekdays }
    OutlinedCard {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WeekOrder.forEach { day ->
                    FilterChip(
                        selected = day in rule.days,
                        onClick = { onChange(rule.copy(days = if (day in rule.days) rule.days - day else rule.days + day)) },
                        label = { Text(dayNames[day]) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HourPicker(rule.startHour) { onChange(rule.copy(startHour = it)) }
                Text("–")
                HourPicker(rule.endHour) { onChange(rule.copy(endHour = it)) }
                Box(Modifier.weight(1f))
                IconButton(onClick = onRemove) {
                    Icon(SimpIcons.Delete, contentDescription = stringResource(Res.string.delete))
                }
            }
        }
    }
}

@Composable
private fun HourPicker(
    value: Int,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("%02d:00".format(value)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (0..23).forEach { hour ->
                DropdownMenuItem(
                    text = { Text("%02d:00".format(hour)) },
                    onClick = {
                        onPick(hour)
                        open = false
                    },
                )
            }
        }
    }
}
