package com.aditya.mutebutton

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var power: MaterialSwitch
    private lateinit var statusText: TextView
    private lateinit var permStatus: TextView
    private lateinit var permButton: MaterialButton
    private lateinit var radioMute: RadioButton
    private lateinit var radioLevel: RadioButton
    private lateinit var slider: Slider
    private lateinit var levelValue: TextView
    private var syncing = false

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        // Keep the layout a comfortable width on the big tablet screen
        val content = findViewById<LinearLayout>(R.id.content)
        val maxW = (640 * resources.displayMetrics.density).roundToInt()
        content.layoutParams = (content.layoutParams as FrameLayout.LayoutParams).apply {
            width = min(resources.displayMetrics.widthPixels, maxW)
        }

        power = findViewById(R.id.powerSwitch)
        statusText = findViewById(R.id.statusText)
        permStatus = findViewById(R.id.permStatus)
        permButton = findViewById(R.id.permButton)
        radioMute = findViewById(R.id.radioMute)
        radioLevel = findViewById(R.id.radioLevel)
        slider = findViewById(R.id.levelSlider)
        levelValue = findViewById(R.id.levelValue)
        val group = findViewById<RadioGroup>(R.id.modeGroup)

        syncing = true
        if (Prefs.mode(this) == Prefs.MODE_LEVEL) group.check(R.id.radioLevel) else group.check(R.id.radioMute)
        slider.value = Prefs.level(this).toFloat()
        syncing = false
        updateLevelUi()

        permButton.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }

        group.setOnCheckedChangeListener { _, checkedId ->
            if (syncing) return@setOnCheckedChangeListener
            Prefs.setMode(this, if (checkedId == R.id.radioLevel) Prefs.MODE_LEVEL else Prefs.MODE_MUTE)
            updateLevelUi()
        }

        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) Prefs.setLevel(this, value.toInt())
            updateLevelUi()
        }

        findViewById<View>(R.id.resetButton).setOnClickListener {
            Prefs.resetPos(this)
            if (Prefs.enabled(this) && Settings.canDrawOverlays(this)) {
                stopService(Intent(this, OverlayService::class.java))
                startOverlay()
            }
            Toast.makeText(this, "Button position reset", Toast.LENGTH_SHORT).show()
        }

        power.setOnCheckedChangeListener { _, checked ->
            if (syncing) return@setOnCheckedChangeListener
            if (checked) {
                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(this, "Allow \"Display over other apps\" first", Toast.LENGTH_LONG).show()
                    syncing = true; power.isChecked = false; syncing = false
                    return@setOnCheckedChangeListener
                }
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Prefs.setEnabled(this, true)
                startOverlay()
            } else {
                Prefs.setEnabled(this, false)
                stopService(Intent(this, OverlayService::class.java))
            }
            updateStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        val hasPerm = Settings.canDrawOverlays(this)
        permButton.visibility = if (hasPerm) View.GONE else View.VISIBLE
        permStatus.text = if (hasPerm) "Allowed" else "Required before turning on"
        syncing = true
        power.isChecked = hasPerm && Prefs.enabled(this)
        syncing = false
        if (hasPerm && Prefs.enabled(this)) startOverlay()
        updateStatus()
    }

    private fun updateStatus() {
        statusText.text =
            if (power.isChecked) "On. Appears while media is playing" else "Off"
    }

    private fun updateLevelUi() {
        val levelMode = radioLevel.isChecked
        slider.isEnabled = levelMode
        levelValue.text = if (levelMode) "${slider.value.toInt()}%" else "0%"
    }

    private fun startOverlay() =
        ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))
}
