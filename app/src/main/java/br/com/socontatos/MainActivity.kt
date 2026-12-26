package br.com.socontatos

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var cardStatus: MaterialCardView
    private lateinit var tvStatusTitle: TextView
    private lateinit var tvStatusDesc: TextView

    private lateinit var btnPermContacts: MaterialButton
    private lateinit var btnPermCallRole: MaterialButton
    private lateinit var btnPermNotifListener: MaterialButton
    private lateinit var btnRestrictedHelp: MaterialButton

    private lateinit var swBlockCalls: SwitchCompat
    private lateinit var swBlockPrivateCalls: SwitchCompat
    private lateinit var swSilenceSms: SwitchCompat

    private lateinit var tvPauseStatus: TextView
    private lateinit var btnPause30: MaterialButton

    private lateinit var etWhitelist: EditText
    private lateinit var btnAddWhitelist: MaterialButton
    private lateinit var layoutWhitelistContainer: LinearLayout

    private lateinit var btnClearHistory: MaterialButton
    private lateinit var tvHistoryEmpty: TextView
    private lateinit var layoutHistoryContainer: LinearLayout

    private val dateFormatter = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private val requestContactsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "A permissão de Contatos é necessária para saber quem está na sua agenda.",
                Toast.LENGTH_LONG
            ).show()
        }
        refreshUi()
    }

    private val requestCallRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun bindViews() {
        cardStatus = findViewById(R.id.cardStatus)
        tvStatusTitle = findViewById(R.id.tvStatusTitle)
        tvStatusDesc = findViewById(R.id.tvStatusDesc)

        btnPermContacts = findViewById(R.id.btnPermContacts)
        btnPermCallRole = findViewById(R.id.btnPermCallRole)
        btnPermNotifListener = findViewById(R.id.btnPermNotifListener)
        btnRestrictedHelp = findViewById(R.id.btnRestrictedHelp)

        swBlockCalls = findViewById(R.id.swBlockCalls)
        swBlockPrivateCalls = findViewById(R.id.swBlockPrivateCalls)
        swSilenceSms = findViewById(R.id.swSilenceSms)

        tvPauseStatus = findViewById(R.id.tvPauseStatus)
        btnPause30 = findViewById(R.id.btnPause30)

        etWhitelist = findViewById(R.id.etWhitelist)
        btnAddWhitelist = findViewById(R.id.btnAddWhitelist)
        layoutWhitelistContainer = findViewById(R.id.layoutWhitelistContainer)

        btnClearHistory = findViewById(R.id.btnClearHistory)
        tvHistoryEmpty = findViewById(R.id.tvHistoryEmpty)
        layoutHistoryContainer = findViewById(R.id.layoutHistoryContainer)
    }

    private fun setupListeners() {
        btnPermContacts.setOnClickListener {
            if (ContactsHelper.hasContactsPermission(this)) {
                Toast.makeText(this, "Leitura de Contatos já está ativada!", Toast.LENGTH_SHORT).show()
            } else {
                requestContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
        }

        btnPermCallRole.setOnClickListener {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                if (roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    Toast.makeText(this, "Filtro de chamadas já está ativo!", Toast.LENGTH_SHORT).show()
                } else {
                    val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    requestCallRoleLauncher.launch(intent)
                }
            } else {
                Toast.makeText(
                    this,
                    "Seu aparelho não disponibiliza filtro de chamadas padrão.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        btnPermNotifListener.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Throwable) {
                Toast.makeText(
                    this,
                    "Abra Configurações > Notificações > Acesso a notificações e ative o Só Contatos.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        btnRestrictedHelp.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Como liberar 'Configuração restrita' (Android 13+)")
                .setMessage(
                    "Quando um APK é instalado fora da Play Store, o Android bloqueia por padrão o Acesso a Notificações até você liberar manualmente:\n\n" +
                        "1. Toque em 'Abrir informações do app' abaixo.\n" +
                        "2. Na tela do Android que abrir, toque nos 3 pontinhos no canto superior direito.\n" +
                        "3. Toque em 'Permitir configurações restritas' e confirme sua digital/PIN.\n" +
                        "4. Depois volte aqui e ative o botão 3 normalmente!"
                )
                .setPositiveButton("Abrir informações do app") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
                .setNegativeButton("Fechar", null)
                .show()
        }

        swBlockCalls.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setCallBlockingEnabled(this, isChecked)
            updateStatusBanner()
        }

        swBlockPrivateCalls.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setPrivateCallBlockingEnabled(this, isChecked)
        }

        swSilenceSms.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setSmsBlockingEnabled(this, isChecked)
            updateStatusBanner()
        }

        btnPause30.setOnClickListener {
            if (Prefs.isTemporarilyPaused(this)) {
                Prefs.cancelPause(this)
                Toast.makeText(this, "Proteção reativada!", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.pauseForMinutes(this, 30)
                Toast.makeText(this, "Bloqueios pausados por 30 minutos.", Toast.LENGTH_SHORT).show()
            }
            refreshUi()
        }

        btnAddWhitelist.setOnClickListener {
            val text = etWhitelist.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) {
                Toast.makeText(this, "Digite um número ou nome de remetente.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Prefs.addWhitelistItem(this, text)
            etWhitelist.setText("")
            renderWhitelist()
        }

        btnClearHistory.setOnClickListener {
            Prefs.clearHistory(this)
            renderHistory()
        }
    }

    private fun refreshUi() {
        val hasContacts = ContactsHelper.hasContactsPermission(this)
        val hasCallRole = isCallScreeningRoleHeld()
        val hasNotifAccess = isNotificationListenerEnabled()

        btnPermContacts.text = if (hasContacts) {
            "✅ 1. Leitura de Contatos permitida"
        } else {
            "⚠️ 1. Permitir leitura de Contatos"
        }

        btnPermCallRole.text = if (hasCallRole) {
            "✅ 2. Filtro de Chamadas ativo"
        } else {
            "⚠️ 2. Definir como Filtro de Chamadas"
        }

        btnPermNotifListener.text = if (hasNotifAccess) {
            "✅ 3. Silenciador de SMS ativo"
        } else {
            "⚠️ 3. Permitir silenciar notificações SMS"
        }

        btnRestrictedHelp.visibility = if (hasNotifAccess) View.GONE else View.VISIBLE

        swBlockCalls.setOnCheckedChangeListener(null)
        swBlockPrivateCalls.setOnCheckedChangeListener(null)
        swSilenceSms.setOnCheckedChangeListener(null)

        swBlockCalls.isChecked = Prefs.isCallBlockingEnabled(this)
        swBlockPrivateCalls.isChecked = Prefs.isPrivateCallBlockingEnabled(this)
        swSilenceSms.isChecked = Prefs.isSmsBlockingEnabled(this)

        swBlockCalls.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setCallBlockingEnabled(this, isChecked)
            updateStatusBanner()
        }
        swBlockPrivateCalls.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setPrivateCallBlockingEnabled(this, isChecked)
        }
        swSilenceSms.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setSmsBlockingEnabled(this, isChecked)
            updateStatusBanner()
        }

        if (Prefs.isTemporarilyPaused(this)) {
            val untilText = dateFormatter.format(Date(Prefs.getPausedUntilMillis(this)))
            tvPauseStatus.text = "⏸️ Proteção pausada temporariamente até $untilText"
            btnPause30.text = "Reativar bloqueios agora"
        } else {
            tvPauseStatus.text = "Esperando entregador ou ligação importante?"
            btnPause30.text = "Pausar bloqueios por 30 minutos"
        }

        updateStatusBanner()
        renderWhitelist()
        renderHistory()
    }

    private fun updateStatusBanner() {
        val hasContacts = ContactsHelper.hasContactsPermission(this)
        val hasCallRole = isCallScreeningRoleHeld()
        val hasNotifAccess = isNotificationListenerEnabled()
        val paused = Prefs.isTemporarilyPaused(this)

        val callsWanted = Prefs.isCallBlockingEnabled(this)
        val smsWanted = Prefs.isSmsBlockingEnabled(this)

        val missing = mutableListOf<String>()
        if (!hasContacts) missing.add("Contatos")
        if (callsWanted && !hasCallRole) missing.add("Filtro de Chamadas")
        if (smsWanted && !hasNotifAccess) missing.add("Acesso a Notificações")

        if (paused) {
            cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            tvStatusTitle.text = "Proteção em pausa temporária"
            val untilText = dateFormatter.format(Date(Prefs.getPausedUntilMillis(this)))
            tvStatusDesc.text = "Volta automaticamente às $untilText."
        } else if (missing.isEmpty() && (callsWanted || smsWanted)) {
            cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
            tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_ok_text))
            tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_ok_text))
            tvStatusTitle.text = "Proteção Ativa"
            tvStatusDesc.text = "Apenas pessoas salvas nos seus Contatos vão tocar ou notificar SMS."
        } else if (!callsWanted && !smsWanted) {
            cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            tvStatusTitle.text = "Proteções desligadas"
            tvStatusDesc.text = "Ative as chaves na seção 2 para filtrar chamadas ou SMS."
        } else {
            cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_warn_text))
            tvStatusTitle.text = "Falta ativar permissão"
            tvStatusDesc.text = "Pendente: ${missing.joinToString(", ")}."
        }
    }

    private fun renderWhitelist() {
        layoutWhitelistContainer.removeAllViews()
        val items = Prefs.getWhitelist(this)
        for (entry in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = entry
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            }
            val btnRemove = android.widget.Button(
                this,
                null,
                android.R.attr.borderlessButtonStyle
            ).apply {
                text = "Remover"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.primary))
                setOnClickListener {
                    Prefs.removeWhitelistItem(this@MainActivity, entry)
                    renderWhitelist()
                }
            }
            row.addView(tv)
            row.addView(btnRemove)
            layoutWhitelistContainer.addView(row)
        }
    }

    private fun renderHistory() {
        layoutHistoryContainer.removeAllViews()
        val history = Prefs.getHistory(this)
        if (history.isEmpty()) {
            tvHistoryEmpty.visibility = View.VISIBLE
            btnClearHistory.visibility = View.GONE
            return
        }

        tvHistoryEmpty.visibility = View.GONE
        btnClearHistory.visibility = View.VISIBLE

        for (item in history) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }

            val topText = TextView(this).apply {
                text = item.sender
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            }

            val timeStr = dateFormatter.format(Date(item.timeMillis))
            val subText = TextView(this).apply {
                text = "${item.type} • $timeStr"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            }

            row.addView(topText)
            row.addView(subText)
            layoutHistoryContainer.addView(row)
        }
    }

    private fun isCallScreeningRoleHeld(): Boolean {
        val roleManager = getSystemService(RoleManager::class.java) ?: return false
        return roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    private fun isNotificationListenerEnabled(): Boolean {
        return NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
