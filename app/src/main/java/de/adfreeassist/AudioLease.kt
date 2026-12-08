package de.adfreeassist

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings

// All callers run on the main thread. The journal must be durable before changing the volume.
internal class AudioLease(private val context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val journal = context.getSharedPreferences("audio-recovery", Context.MODE_PRIVATE)
    val pending get() = journal.contains("original")

    private fun volume() = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private fun setVolume(value: Int) = manager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)

    fun mute(): Boolean = try {
        val previous = volume()
        val boot = bootCount()
        if (pending || previous <= 0 || boot < 0 || manager.isVolumeFixed ||
            manager.getStreamMinVolume(AudioManager.STREAM_MUSIC) != 0) false
        else if (!journal.edit().putInt("original", previous)
                .putInt("boot", boot).putLong("started", SystemClock.elapsedRealtime()).commit()) false
        else {
            setVolume(0)
            if (volume() == 0) true else {
                clear()
                false
            }
        }
    } catch (_: RuntimeException) {
        restore()
        audioIssue.value = true
        false
    }

    fun releaseIfChanged(): Boolean = try {
        if (pending && volume() != 0) {
            clear()
            true
        } else false
    } catch (_: RuntimeException) {
        audioIssue.value = true
        false
    }

    fun restore() {
        if (!pending) return
        try {
            val age = SystemClock.elapsedRealtime() - journal.getLong("started", -1L)
            val boot = bootCount()
            if (boot >= 0 && boot == journal.getInt("boot", -2) && age in 0..300_000L) {
                val original = journal.getInt("original", 0)
                restorationVolume(original, 0, volume())?.let {
                    setVolume(it)
                    if (volume() == 0) {
                        audioIssue.value = true
                        return
                    }
                }
            } else audioIssue.value = true
            clear()
        } catch (_: RuntimeException) { audioIssue.value = true }
    }

    private fun clear() {
        if (!journal.edit().clear().commit()) audioIssue.value = true
    }
}
