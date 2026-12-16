package com.example.alarmes

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale

data class AlarmEntry(val id: Int, val hour: Int, val minute: Int, val label: String, val description: String, val weekdays: Set<Int>, val dateMillis: Long?, val enabled: Boolean, val category: String = "Rotina", val monthlyDay: Int? = null)

private enum class AlarmStateFilter(val buttonLabel: String) {
    ALL("ON/OFF"), ACTIVE("ON"), INACTIVE("OFF")
}

class MainActivity : AppCompatActivity() {
    private lateinit var list: LinearLayout
    private val alarms = mutableListOf<AlarmEntry>()
    private val categories = mutableListOf("Rotina", "Sugestões", "Pontuais")
    private var selectedCategory: String? = null
    private var selectedWeekday: Int? = null
    private var selectedDate: Long? = null
    private var selectedRelativeDay: String? = null
    private var selectedAlarmState: AlarmStateFilter = AlarmStateFilter.ALL
    private var isHomeScreen = true
    private val prefs by lazy { getSharedPreferences("alarms", MODE_PRIVATE) }
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { renderAlarms() }
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportAlarms(uri)
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importAlarms(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        loadAlarms()
        loadCategories()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isHomeScreen) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                } else showHome()
            }
        })
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        showHome()
    }

    private fun displayPage(root: LinearLayout) {
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun createPage(): LinearLayout {
        val horizontalPadding = dp(20)
        val topPadding = dp(24)
        val bottomPadding = dp(28)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (isDarkMode()) 0xFF12121A.toInt() else 0xFFFFFBFF.toInt())
            setPadding(horizontalPadding, topPadding, horizontalPadding, bottomPadding)
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
                val safeInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                view.setPadding(
                    horizontalPadding + safeInsets.left,
                    topPadding + safeInsets.top,
                    horizontalPadding + safeInsets.right,
                    bottomPadding + safeInsets.bottom
                )
                windowInsets
            }
        }
    }

    private fun addPageHeader(root: LinearLayout, title: String) {
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val heading = TextView(this).apply {
            text = title
            textSize = 26f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(if (isDarkMode()) 0xFFF0EDFF.toInt() else 0xFF29304F.toInt())
        }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        if (isHomeScreen) {
            header.addView(TextView(this).apply {
                text = selectedAlarmState.buttonLabel
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(surfaceColor(0xFF827E95.toInt(), 0xFFA8A3B8.toInt()))
                background = roundedBackground(surfaceColor(0xFFF0EDFF.toInt(), 0xFF292738.toInt()), 16f)
                isClickable = true
                isFocusable = true
                contentDescription = "Filtrar alarmes: ${selectedAlarmState.buttonLabel}"
                setOnClickListener {
                    selectedAlarmState = when (selectedAlarmState) {
                        AlarmStateFilter.ALL -> AlarmStateFilter.ACTIVE
                        AlarmStateFilter.ACTIVE -> AlarmStateFilter.INACTIVE
                        AlarmStateFilter.INACTIVE -> AlarmStateFilter.ALL
                    }
                    showHome()
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
            header.addView(android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_filter_alt_off)
                scaleType = android.widget.ImageView.ScaleType.CENTER
                imageTintList = android.content.res.ColorStateList.valueOf(
                    surfaceColor(0xFF827E95.toInt(), 0xFFA8A3B8.toInt())
                )
                background = roundedBackground(surfaceColor(0xFFF0EDFF.toInt(), 0xFF292738.toInt()), 16f)
                contentDescription = "Remover todos os filtros"
                setOnClickListener {
                    selectedCategory = null
                    selectedWeekday = null
                    selectedDate = null
                    selectedRelativeDay = null
                    selectedAlarmState = AlarmStateFilter.ALL
                    showHome()
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
        }
        val menuButton = TextView(this).apply {
            text = "☰"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(if (isDarkMode()) 0xFFF0EDFF.toInt() else 0xFF29304F.toInt())
            background = roundedBackground(surfaceColor(0xFFF0EDFF.toInt(), 0xFF292738.toInt()), 16f)
            contentDescription = "Menu"
            setOnClickListener {
                android.widget.PopupMenu(this@MainActivity, this).apply {
                    menu.add(0, 0, 0, "Alarmes")
                    menu.add(0, 1, 1, "Importar / Exportar")
                    menu.add(0, 2, 2, "Categorias")
                    menu.add(0, 3, 3, "Widgets")
                    setOnMenuItemClickListener { item ->
                        when (item.itemId) {
                            0 -> showHome()
                            1 -> showCsvToolsScreen()
                            2 -> showCategoriesScreen()
                            3 -> showSentenceScreen()
                        }
                        true
                    }
                }.show()
            }
        }
        header.addView(menuButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    }

    private fun showHome() {
        isHomeScreen = true
        val root = createPage()
        addPageHeader(root, "⏰  Alarmes")
        val categorySelector = TextView(this).apply {
            text = (selectedCategory ?: "Todas as categorias") + "   ▾"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            setTextColor(surfaceColor(0xFF4F467B.toInt(), 0xFFE0DAFA.toInt()))
            background = roundedBackground(surfaceColor(0xFFEDEAFF.toInt(), 0xFF292738.toInt()), 16f)
            contentDescription = "Filtrar por categoria"
            setOnClickListener {
                android.widget.PopupMenu(this@MainActivity, this).apply {
                    menu.add("Todas as categorias").setOnMenuItemClickListener {
                        selectedCategory = null
                        showHome()
                        true
                    }
                    categories.forEach { category ->
                        menu.add(category).setOnMenuItemClickListener {
                            selectedCategory = category
                            showHome()
                            true
                        }
                    }
                }.show()
            }
        }
        root.addView(categorySelector, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) })
        val weekdaySelector = TextView(this).apply {
            text = (selectedRelativeDay
                ?: selectedDate?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(it) }
                ?: selectedWeekday?.let { weekdayNames[it - 1] }
                ?: "Todos os dias") + "   ▾"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            setTextColor(surfaceColor(0xFF4F467B.toInt(), 0xFFE0DAFA.toInt()))
            background = roundedBackground(surfaceColor(0xFFEDEAFF.toInt(), 0xFF292738.toInt()), 16f)
            contentDescription = "Filtrar por dia"
            setOnClickListener {
                android.widget.PopupMenu(this@MainActivity, this).apply {
                    menu.add("Todos os dias").setOnMenuItemClickListener {
                        selectedWeekday = null
                        selectedDate = null
                        selectedRelativeDay = null
                        showHome()
                        true
                    }
                    listOf("Hoje", "Amanhã", "Ontem").forEach { label ->
                        menu.add(label).setOnMenuItemClickListener {
                            selectedWeekday = null
                            selectedRelativeDay = label
                            selectedDate = Calendar.getInstance().apply {
                                set(Calendar.HOUR_OF_DAY, 0)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                                add(Calendar.DAY_OF_YEAR, when (label) {
                                    "Amanhã" -> 1
                                    "Ontem" -> -1
                                    else -> 0
                                })
                            }.timeInMillis
                            showHome()
                            true
                        }
                    }
                    menu.add("Escolher uma data").setOnMenuItemClickListener {
                        val initialDate = Calendar.getInstance().apply {
                            selectedDate?.let { timeInMillis = it }
                        }
                        DatePickerDialog(this@MainActivity, { _, year, month, day ->
                            selectedWeekday = null
                            selectedRelativeDay = null
                            selectedDate = Calendar.getInstance().apply {
                                set(year, month, day, 0, 0, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            showHome()
                        }, initialDate.get(Calendar.YEAR), initialDate.get(Calendar.MONTH), initialDate.get(Calendar.DAY_OF_MONTH)).show()
                        true
                    }
                    weekdayNames.forEachIndexed { index, day ->
                        menu.add(day).setOnMenuItemClickListener {
                            selectedWeekday = index + 1
                            selectedDate = null
                            selectedRelativeDay = null
                            showHome()
                            true
                        }
                    }
                }.show()
            }
        }
        root.addView(weekdaySelector, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(12) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply {
            text = "＋   Adicionar alarme"
            textSize = 17f
            setTextColor(0xFFFFFFFF.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = roundedBackground(if (isDarkMode()) 0xFF6658C9.toInt() else 0xFF7667E8.toInt(), 24f)
            isAllCaps = false
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setOnClickListener { showCreateDialog() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        displayPage(root)
        renderAlarms()
    }

    private fun showSentenceScreen() {
        isHomeScreen = false
        val root = createPage()
        addPageHeader(root, "Widgets")
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Choose the text and background color for each home screen widget."
            textSize = 15f
            setTextColor(surfaceColor(0xFF65657A.toInt(), 0xFFCAC6D8.toInt()))
            setPadding(0, 0, 0, dp(18))
        })
        val scroll = ScrollView(this)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        (1..3).forEach { number ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(16), dp(18), dp(16))
                background = roundedBackground(surfaceColor(0xFFF2F0FF.toInt(), 0xFF252338.toInt()), 22f)
            }
            card.addView(TextView(this).apply {
                text = "Widget $number"
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(surfaceColor(0xFF29304F.toInt(), 0xFFF0EDFF.toInt()))
            })
            val sentence = prefs.getString("sentence_$number", null)?.takeIf(String::isNotBlank)
            card.addView(TextView(this).apply {
                text = sentence ?: "No text saved yet."
                textSize = 16f
                setTextColor(surfaceColor(0xFF65657A.toInt(), 0xFFCAC6D8.toInt()))
                setPadding(0, dp(8), 0, dp(12))
            })
            card.addView(Button(this).apply {
                text = if (sentence == null) "＋   Add text" else "✎   Edit text"
                isAllCaps = false
                setTextColor(0xFFFFFFFF.toInt())
                background = roundedBackground(surfaceColor(0xFF7667E8.toInt(), 0xFF6658C9.toInt()), 18f)
                setOnClickListener { showSentenceEditor(number) }
            }, LinearLayout.LayoutParams(-1, dp(48)))
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        }
        displayPage(root)
    }

    private fun showSentenceEditor(widgetNumber: Int) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val sentenceInput = EditText(this).apply {
            hint = "Write text for this widget"
            minLines = 2
            maxLines = 4
            setText(prefs.getString("sentence_$widgetNumber", ""))
            gravity = Gravity.TOP
        }
        form.addView(sentenceInput, LinearLayout.LayoutParams(-1, -2))
        form.addView(TextView(this).apply {
            text = "Widget background"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        })
        val colorNames = listOf("Lavender", "Blue", "Peach", "Mint", "Rose", "Dark")
        val colors = listOf(0xFFEDEAFF.toInt(), 0xFFDCEBFF.toInt(), 0xFFFFE7D8.toInt(), 0xFFDDF3E4.toInt(), 0xFFF9DDE5.toInt(), 0xFF302B48.toInt())
        val choices = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val selected = prefs.getInt("sentence_color_$widgetNumber", colors.first())
        colorNames.forEachIndexed { index, name ->
            choices.addView(android.widget.RadioButton(this).apply {
                id = android.view.View.generateViewId()
                text = name
                tag = colors[index]
                isChecked = colors[index] == selected
            })
        }
        form.addView(choices)
        form.addView(TextView(this).apply {
            text = "Text size"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        })
        val sizeOptions = listOf(
            "Auto (fits text)" to 0,
            "Compact (16 sp)" to 16,
            "Regular (18 sp)" to 18,
            "Large (22 sp)" to 22,
            "Extra large (26 sp)" to 26
        )
        val selectedSize = prefs.getInt("sentence_size_$widgetNumber", 0)
        val sizePicker = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                sizeOptions.map { it.first }
            )
            setSelection(sizeOptions.indexOfFirst { it.second == selectedSize }.coerceAtLeast(0))
        }
        form.addView(TextView(this).apply {
            text = "Auto adjusts to the text and widget size."
            textSize = 13f
            setTextColor(surfaceColor(0xFF65657A.toInt(), 0xFFCAC6D8.toInt()))
            setPadding(0, dp(4), 0, 0)
        })
        form.addView(sizePicker, LinearLayout.LayoutParams(-1, dp(48)))
        AlertDialog.Builder(this)
            .setTitle("Widget $widgetNumber")
            .setView(form)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = sentenceInput.text.toString().trim()
                        val checkedColor = choices.findViewById<android.widget.RadioButton>(choices.checkedRadioButtonId)
                            ?.tag as? Int ?: colors.first()
                        val checkedSize = sizeOptions.getOrNull(sizePicker.selectedItemPosition)?.second ?: 0
                        prefs.edit()
                            .putString("sentence_$widgetNumber", value.takeIf(String::isNotEmpty))
                            .putInt("sentence_color_$widgetNumber", checkedColor)
                            .putInt("sentence_size_$widgetNumber", checkedSize)
                            .apply()
                        updateSentenceWidgets(this, widgetNumber)
                        dialog.dismiss()
                        showSentenceScreen()
                    }
                }
                dialog.show()
            }
    }

    private fun showCsvToolsScreen() {
        isHomeScreen = false
        val root = createPage()
        addPageHeader(root, "Importar / Exportar")
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Transfira os seus alarmes através de um ficheiro CSV. Também pode importar ficheiros exportados por versões anteriores."
            textSize = 16f
            setTextColor(surfaceColor(0xFF65657A.toInt(), 0xFFCAC6D8.toInt()))
            setPadding(0, 0, 0, dp(20))
        })
        content.addView(Button(this).apply {
            text = "Importar ficheiro CSV"
            isAllCaps = false
            setTextColor(0xFFFFFFFF.toInt())
            background = roundedBackground(surfaceColor(0xFF6555D8.toInt(), 0xFF6658C9.toInt()), 18f)
            setOnClickListener { importLauncher.launch(arrayOf("*/*")) }
        }, LinearLayout.LayoutParams(-1, dp(56)).apply { bottomMargin = dp(12) })
        content.addView(Button(this).apply {
            text = "Exportar alarmes para CSV"
            isAllCaps = false
            setTextColor(surfaceColor(0xFF4F467B.toInt(), 0xFFE0DAFA.toInt()))
            background = roundedBackground(surfaceColor(0xFFEDEAFF.toInt(), 0xFF292738.toInt()), 18f)
            setOnClickListener { exportLauncher.launch("alarmes.csv") }
        }, LinearLayout.LayoutParams(-1, dp(56)))
        root.addView(content)
        displayPage(root)
    }

    private fun showCategoriesScreen() {
        isHomeScreen = false
        val root = createPage()
        addPageHeader(root, "Categorias")
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "Escolha uma categoria ao criar ou editar um alarme."
            textSize = 15f
            setTextColor(surfaceColor(0xFF65657A.toInt(), 0xFFCAC6D8.toInt()))
            setPadding(0, 0, 0, dp(12))
        })
        categories.toList().forEach { category ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(10))
                background = roundedBackground(surfaceColor(0xFFF2F0FF.toInt(), 0xFF252338.toInt()), 18f)
            }
            row.addView(TextView(this).apply {
                text = category
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(surfaceColor(0xFF29304F.toInt(), 0xFFF0EDFF.toInt()))
                setPadding(0, 0, 0, dp(6))
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(this).apply {
                text = "Renomear"
                isAllCaps = false
                setTextColor(surfaceColor(0xFF4F467B.toInt(), 0xFFE0DAFA.toInt()))
                background = roundedBackground(surfaceColor(0xFFEDEAFF.toInt(), 0xFF292738.toInt()), 14f)
                setOnClickListener { promptRenameCategory(category) }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
            actions.addView(Button(this).apply {
                text = "Apagar"
                isAllCaps = false
                isEnabled = categories.size > 1
                setTextColor(surfaceColor(0xFF9B3932.toInt(), 0xFFFFB4AB.toInt()))
                background = roundedBackground(surfaceColor(0xFFFFE9E6.toInt(), 0xFF482522.toInt()), 14f)
                setOnClickListener { confirmDeleteCategory(category) }
            }, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(actions)
            content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        content.addView(Button(this).apply {
            text = "＋  Adicionar categoria"
            textSize = 16f
            isAllCaps = false
            setTextColor(0xFFFFFFFF.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = roundedBackground(if (isDarkMode()) 0xFF6658C9.toInt() else 0xFF7667E8.toInt(), 24f)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setOnClickListener { promptAddCategory() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        displayPage(root)
    }

    private fun promptRenameCategory(category: String) {
        val input = EditText(this).apply { setText(category); setSelection(text.length) }
        AlertDialog.Builder(this).setTitle("Renomear categoria").setView(input)
            .setNegativeButton("Cancelar", null).setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && (name == category || name !in categories)) {
                    categories[categories.indexOf(category)] = name
                    alarms.indices.forEach { i -> if (alarms[i].category == category) alarms[i] = alarms[i].copy(category = name) }
                    if (selectedCategory == category) selectedCategory = name
                    saveCategories(); persist(); showCategoriesScreen()
                }
            }.show()
    }

    private fun promptAddCategory() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val input = EditText(this).apply {
            hint = "Nome da categoria"
            setPadding(dp(16), dp(13), dp(16), dp(13))
            background = roundedBackground(
                surfaceColor(0xFFF2F0FF.toInt(), 0xFF262438.toInt()),
                20f
            )
        }
        form.addView(input)
        AlertDialog.Builder(this).setTitle("Nova categoria").setView(form)
            .setNegativeButton("Cancelar", null).setPositiveButton("Adicionar") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && name !in categories) {
                    categories.add(name)
                    selectedCategory = name
                    saveCategories()
                    showHome()
                }
            }.show()
    }

    private fun confirmDeleteCategory(category: String) {
        val fallback = categories.first { it != category }
        AlertDialog.Builder(this).setMessage("Apagar ‘$category’? Os alarmes passam para ‘$fallback’.")
            .setNegativeButton("Cancelar", null).setPositiveButton("Apagar") { _, _ ->
                categories.remove(category)
                alarms.indices.forEach { i -> if (alarms[i].category == category) alarms[i] = alarms[i].copy(category = fallback) }
                if (selectedCategory == category) selectedCategory = null
                saveCategories(); persist(); showCategoriesScreen()
            }.show()
    }

    override fun onResume() {
        super.onResume()
        if (alarms.isNotEmpty()) alarms.filter { it.enabled }.forEach(::schedule)
    }

    private fun showCreateDialog(existing: AlarmEntry? = null) {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0) }
        val label = EditText(this).apply { hint = "Nome do alarme (opcional)"; setText(existing?.label.orEmpty()); setPadding(dp(16), dp(13), dp(16), dp(13)); background = roundedBackground(surfaceColor(0xFFF2F0FF.toInt(), 0xFF262438.toInt()), 20f) }
        form.addView(label)
        val description = EditText(this).apply { hint = "Descrição curta (opcional)"; setText(existing?.description.orEmpty()); setPadding(dp(16), dp(13), dp(16), dp(13)); background = roundedBackground(surfaceColor(0xFFFFF1EC.toInt(), 0xFF30231F.toInt()), 20f) }
        form.addView(description, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val enabledSwitch = SwitchCompat(this).apply {
            text = if (existing?.enabled != false) "Alarme ativo" else "Alarme inativo"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(surfaceColor(0xFF29304F.toInt(), 0xFFF0EDFF.toInt()))
            isChecked = existing?.enabled ?: true
        }
        val enabledRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(12), dp(8))
            fun updateStateColor(isEnabled: Boolean) {
                background = roundedBackground(
                    if (isEnabled) surfaceColor(0xFFE7F4EA.toInt(), 0xFF203D2B.toInt())
                    else surfaceColor(0xFFFFE3E0.toInt(), 0xFF482522.toInt()),
                    18f
                )
                enabledSwitch.text = if (isEnabled) "Alarme ativo" else "Alarme inativo"
            }
            updateStateColor(enabledSwitch.isChecked)
            enabledSwitch.setOnCheckedChangeListener { _, checked -> updateStateColor(checked) }
            addView(enabledSwitch, LinearLayout.LayoutParams(-1, -2))
        }
        form.addView(enabledRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        form.addView(TextView(this).apply {
            text = "TIPO DE ALARME"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            letterSpacing = 0.08f
            setTextColor(surfaceColor(0xFF6555D8.toInt(), 0xFFCEC6FF.toInt()))
            setPadding(dp(4), dp(18), 0, dp(4))
        })
        form.addView(TextView(this).apply {
            text = "Escolha como quer organizar este alarme"
            textSize = 13f
            setTextColor(surfaceColor(0xFF65657A.toInt(), 0xFFCAC6D8.toInt()))
            setPadding(dp(4), 0, 0, dp(6))
        })
        val categoryPicker = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, categories)
            setSelection(categories.indexOf(existing?.category).takeIf { it >= 0 } ?: 0)
            background = roundedBackground(surfaceColor(0xFFEDEAFF.toInt(), 0xFF302B48.toInt()), 16f)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        var previousCategory = categoryPicker.selectedItem?.toString()
        categoryPicker.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit

            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                val category = categories.getOrNull(position)
                if (existing == null && category == "Sugestões" && previousCategory != "Sugestões" && label.text.isNullOrBlank()) {
                    label.setText("Sugestão 💡")
                }
                previousCategory = category
            }
        }
        form.addView(categoryPicker, LinearLayout.LayoutParams(-1, dp(56)).apply { bottomMargin = dp(4) })
        var hour = existing?.hour ?: 8
        var minute = existing?.minute ?: 0
        val timeLabel = TextView(this).apply { text = "◷   %02d:%02d".format(hour, minute); textSize = 30f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(if (isDarkMode()) 0xFFCEC6FF.toInt() else 0xFF6555D8.toInt()); gravity = Gravity.CENTER; setPadding(0, dp(18), 0, dp(18)); background = roundedBackground(surfaceColor(0xFFF2F0FF.toInt(), 0xFF262438.toInt()), 24f) }
        form.addView(timeLabel)
        timeLabel.setOnClickListener { TimePickerDialog(this, { _, h, m -> hour = h; minute = m; timeLabel.text = "◷   %02d:%02d".format(h, m) }, hour, minute, true).show() }
        val mode = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)); background = roundedBackground(surfaceColor(0xFFF7F6FC.toInt(), 0xFF1E1D29.toInt()), 20f) }
        val onceId = android.view.View.generateViewId()
        val weeklyId = android.view.View.generateViewId()
        val monthlyId = android.view.View.generateViewId()
        val once = android.widget.RadioButton(this).apply { id = onceId; text = "Uma vez, numa data específica" }
        val weekly = android.widget.RadioButton(this).apply { id = weeklyId; text = "Repetir em dias da semana" }
        val monthly = android.widget.RadioButton(this).apply { id = monthlyId; text = "Repetir todos os meses" }
        mode.addView(once); mode.addView(weekly); mode.addView(monthly)
        form.addView(mode, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        val days = listOf("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo")
        val checks = days.mapIndexed { index, day -> CheckBox(this).apply { text = day; tag = index + 1; isChecked = existing?.weekdays?.contains(index + 1) ?: (index < 5); visibility = android.view.View.GONE } }
        checks.forEach { form.addView(it) }
        var selectedDate: Long? = existing?.dateMillis ?: Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        var selectedMonthlyDay = existing?.monthlyDay ?: 1
        val dateButton = Button(this).apply {
            text = existing?.dateMillis?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(it) }
                ?: existing?.monthlyDay?.let { "Dia $it de cada mês" } ?: "Escolher data"
            isAllCaps = false
            setTextColor(if (isDarkMode()) 0xFFCEC6FF.toInt() else 0xFF6555D8.toInt())
            background = roundedBackground(surfaceColor(0xFFEDEAFF.toInt(), 0xFF302B48.toInt()), 20f)
            setOnClickListener {
                if (mode.checkedRadioButtonId == monthlyId) {
                    val picker = android.widget.NumberPicker(this@MainActivity).apply { minValue = 1; maxValue = 31; value = selectedMonthlyDay }
                    AlertDialog.Builder(this@MainActivity).setTitle("Dia de cada mês").setView(picker)
                        .setNegativeButton("Cancelar", null).setPositiveButton("OK") { _, _ ->
                            selectedMonthlyDay = picker.value
                            text = "Dia $selectedMonthlyDay de cada mês"
                        }.show()
                } else {
                    val now = Calendar.getInstance().apply { existing?.dateMillis?.let { timeInMillis = it } }
                    DatePickerDialog(this@MainActivity, { _, y, m, d ->
                        val date = Calendar.getInstance().apply { set(y, m, d, hour, minute, 0); set(Calendar.MILLISECOND, 0) }
                        selectedDate = date.timeInMillis
                        text = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(date.time)
                    }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show()
                }
            }
        }
        form.addView(dateButton)
        mode.setOnCheckedChangeListener { _, checkedId ->
            val isWeekly = checkedId == weeklyId
            checks.forEach { it.visibility = if (isWeekly) android.view.View.VISIBLE else android.view.View.GONE }
            dateButton.visibility = if (isWeekly) android.view.View.GONE else android.view.View.VISIBLE
            dateButton.text = if (checkedId == monthlyId) "Dia $selectedMonthlyDay de cada mês"
                else selectedDate?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(it) } ?: "Escolher data"
        }
        val initialMode = when {
            !existing?.weekdays.isNullOrEmpty() -> weeklyId
            existing?.monthlyDay != null -> monthlyId
            else -> onceId
        }
        mode.check(initialMode)
        checks.forEach { it.visibility = if (initialMode == weeklyId) android.view.View.VISIBLE else android.view.View.GONE }
        dateButton.visibility = if (initialMode == weeklyId) android.view.View.GONE else android.view.View.VISIBLE
        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(form)
        }
        AlertDialog.Builder(this).setTitle(if (existing == null) "Novo alarme" else "Editar alarme").setView(scrollView)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val modeId = mode.checkedRadioButtonId
                        val weeklyMode = modeId == weeklyId
                        val monthlyMode = modeId == monthlyId
                        val chosenDays = if (weeklyMode) checks.filter { it.isChecked }.map { it.tag as Int }.toSet() else emptySet()
                        if (weeklyMode && chosenDays.isEmpty()) { checks.first().error = "Escolha pelo menos um dia"; return@setOnClickListener }
                        if (modeId == onceId && selectedDate == null) { dateButton.error = "Escolha uma data"; return@setOnClickListener }
                        val alarmDate = selectedDate?.let { millis -> Calendar.getInstance().apply { timeInMillis = millis; set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis }
                        val entry = AlarmEntry(existing?.id ?: (System.currentTimeMillis() and 0x7fffffff).toInt(), hour, minute, label.text.toString().trim(), description.text.toString().trim(), chosenDays, if (weeklyMode || monthlyMode) null else alarmDate, enabledSwitch.isChecked, categoryPicker.selectedItem?.toString() ?: categories.first(), if (monthlyMode) selectedMonthlyDay else null)
                        if (existing == null) { alarms.add(entry); schedule(entry) } else update(entry)
                        persist(); renderAlarms(); dialog.dismiss()
                        if (Build.VERSION.SDK_INT >= 31 && !(getSystemService(ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms() && !prefs.getBoolean("exact_permission_requested", false)) {
                            prefs.edit().putBoolean("exact_permission_requested", true).apply()
                            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:$packageName")))
                        }
                    }
                }
                dialog.show()
            }
    }

    private fun renderAlarms() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val visibleAlarms = alarms.filter { alarm ->
            (selectedCategory == null || alarm.category == selectedCategory) &&
                (selectedAlarmState == AlarmStateFilter.ALL || alarm.enabled == (selectedAlarmState == AlarmStateFilter.ACTIVE)) && when {
                selectedDate != null -> alarm.isScheduledOnDate(selectedDate!!)
                selectedWeekday != null -> alarm.isScheduledOnWeekday(selectedWeekday!!)
                else -> true
            }
        }
        if (visibleAlarms.isEmpty()) {
            val noAlarmsExist = alarms.isEmpty()
            val message = when {
                noAlarmsExist -> "Ainda não tem alarmes."
                selectedDate != null -> "Sem alarmes para ${DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(selectedDate)}."
                selectedWeekday != null -> "Sem alarmes para ${weekdayNames[selectedWeekday!! - 1].lowercase(Locale.getDefault())}."
                selectedCategory != null -> "Sem alarmes nesta categoria."
                else -> "Sem alarmes."
            }
            list.addView(TextView(this).apply { text = message; textSize = 17f; setPadding(0, 28, 0, 28) })
        }
        visibleAlarms.sortedBy { nextTime(it) }.forEachIndexed { index, alarm ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(16), dp(14), dp(16)); background = roundedBackground(if (isDarkMode()) { if (index % 2 == 0) 0xFF252338.toInt() else 0xFF30231F.toInt() } else { if (index % 2 == 0) 0xFFF2F0FF.toInt() else 0xFFFFF3EE.toInt() }, 24f) }
            val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            details.addView(TextView(this).apply { text = "%02d:%02d".format(alarm.hour, alarm.minute); textSize = 30f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(if (isDarkMode()) 0xFFF0EDFF.toInt() else 0xFF29304F.toInt()) })
            val subtitle = when {
                alarm.weekdays.isNotEmpty() -> alarm.weekdays.sorted().joinToString(" · ") { daysShort[it - 1] }
                alarm.monthlyDay != null -> "Dia ${alarm.monthlyDay} de cada mês"
                alarm.dateMillis != null -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(alarm.dateMillis)
                else -> ""
            }
            details.addView(TextView(this).apply { text = alarm.category; textSize = 12f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(if (isDarkMode()) 0xFFCEC6FF.toInt() else 0xFF6555D8.toInt()); setPadding(0, dp(2), 0, 0) })
            details.addView(TextView(this).apply { text = listOf(alarm.label, alarm.description, subtitle).filter { it.isNotBlank() }.joinToString("  •  "); textSize = 13f; setTextColor(if (isDarkMode()) 0xFFCAC6D8.toInt() else 0xFF65657A.toInt()); setPadding(0, dp(3), 0, 0) })
            row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            val status = TextView(this).apply {
                text = if (alarm.enabled) "ON" else "OFF"
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(9), dp(6), dp(9), dp(6))
                setTextColor(if (alarm.enabled) surfaceColor(0xFF176B3A.toInt(), 0xFF8FE0A8.toInt()) else surfaceColor(0xFFB3261E.toInt(), 0xFFFFB4AB.toInt()))
                background = roundedBackground(if (alarm.enabled) surfaceColor(0xFFD8F3DF.toInt(), 0xFF203D2B.toInt()) else surfaceColor(0xFFFFE3E0.toInt(), 0xFF482522.toInt()), 12f)
            }
            val control = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(status)
                addView(android.widget.Switch(this@MainActivity).apply {
                    isChecked = alarm.enabled
                    setOnCheckedChangeListener { _, on ->
                        update(alarm.copy(enabled = on))
                        renderAlarms()
                    }
                }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
            }
            row.addView(control)
            row.setOnClickListener { showCreateDialog(alarm) }
            row.setOnLongClickListener {
                val alarmDetails = listOf(alarm.label, alarm.description)
                    .filter(String::isNotBlank)
                    .joinToString("\n")
                    .ifBlank { "Este alarme não tem título nem descrição." }
                AlertDialog.Builder(this)
                    .setTitle("Apagar alarme?")
                    .setMessage(alarmDetails)
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Apagar") { _, _ ->
                        cancel(alarm)
                        alarms.removeAll { it.id == alarm.id }
                        persist()
                        renderAlarms()
                        android.widget.Toast.makeText(this, "Alarme apagado", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .show()
                true
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }
    }

    private fun loadCategories() {
        val raw = prefs.getString("categories", null) ?: return
        val stored = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return
        categories.clear()
        for (i in 0 until stored.length()) stored.optString(i).trim().takeIf(String::isNotEmpty)?.let(categories::add)
        if (categories.isEmpty()) categories.add("Rotina")
    }

    private fun saveCategories() {
        val values = org.json.JSONArray()
        categories.forEach { values.put(it) }
        prefs.edit().putString("categories", values.toString()).apply()
    }

    private fun isDarkMode(): Boolean =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun surfaceColor(light: Int, dark: Int): Int = if (isDarkMode()) dark else light

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(color: Int, radiusDp: Float): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp.toInt()).toFloat() }

    private val daysShort = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
    private val weekdayNames = listOf("Segundas-feiras", "Terças-feiras", "Quartas-feiras", "Quintas-feiras", "Sextas-feiras", "Sábados", "Domingos")
    private fun AlarmEntry.isScheduledOnWeekday(weekday: Int): Boolean {
        if (monthlyDay != null) {
            val now = Calendar.getInstance()
            val occurrence = (now.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.DAY_OF_MONTH, monthlyDay.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, 1)
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.DAY_OF_MONTH, monthlyDay.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                }
            }
            return (occurrence.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1 == weekday
        }
        if (weekdays.isNotEmpty()) return weekday in weekdays
        val date = dateMillis ?: return false
        val dayOfWeek = Calendar.getInstance().apply { timeInMillis = date }.get(Calendar.DAY_OF_WEEK)
        return (dayOfWeek + 5) % 7 + 1 == weekday
    }

    private fun AlarmEntry.isScheduledOnDate(selectedDateMillis: Long): Boolean {
        val selected = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
        if (monthlyDay != null) return selected.get(Calendar.DAY_OF_MONTH) == monthlyDay.coerceAtMost(selected.getActualMaximum(Calendar.DAY_OF_MONTH))
        if (weekdays.isNotEmpty()) {
            val weekday = (selected.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            return weekday in weekdays
        }
        val alarmDate = dateMillis ?: return false
        val scheduled = Calendar.getInstance().apply { timeInMillis = alarmDate }
        return selected.get(Calendar.YEAR) == scheduled.get(Calendar.YEAR) &&
            selected.get(Calendar.DAY_OF_YEAR) == scheduled.get(Calendar.DAY_OF_YEAR)
    }
    private fun update(entry: AlarmEntry) { val i = alarms.indexOfFirst { it.id == entry.id }; if (i >= 0) { cancel(alarms[i]); alarms[i] = entry; if (entry.enabled) schedule(entry); persist() } }
    private fun nextTime(a: AlarmEntry): Long {
        val nowMillis = System.currentTimeMillis()
        if (a.monthlyDay != null) {
            val now = Calendar.getInstance()
            return (0..1).asSequence().map { offset ->
                (now.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, offset)
                    set(Calendar.DAY_OF_MONTH, a.monthlyDay.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH)))
                    set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute)
                    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }
            }.first { it.timeInMillis > nowMillis }.timeInMillis
        }
        if (a.weekdays.isEmpty()) return a.dateMillis ?: Long.MAX_VALUE
        val now = Calendar.getInstance()
        return (0..7).map { offset -> (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset); set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) } }
            .first { (it.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1 in a.weekdays && it.timeInMillis > nowMillis }.timeInMillis
    }
    private fun schedule(a: AlarmEntry) {
        if (!a.enabled) return
        val trigger = runCatching { nextTime(a) }.getOrNull() ?: return
        if (trigger <= System.currentTimeMillis()) return
        val manager = getSystemService(ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, AlarmReceiver::class.java).putExtra("id", a.id).putExtra("label", a.label).putExtra("description", a.description).putExtra("hour", a.hour).putExtra("minute", a.minute).putExtra("weekly", a.weekdays.isNotEmpty()).putExtra("days", a.weekdays.joinToString(",")).putExtra("monthlyDay", a.monthlyDay ?: -1)
        val pending = PendingIntent.getBroadcast(this, a.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT >= 31 && manager.canScheduleExactAlarms()) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
    }
    private fun cancel(a: AlarmEntry) {
        val intent = Intent(this, AlarmReceiver::class.java)
        val pending = PendingIntent.getBroadcast(this, a.id, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if (pending != null) (getSystemService(ALARM_SERVICE) as AlarmManager).cancel(pending)
    }
    private fun persist() {
        val arr = org.json.JSONArray()
        alarms.forEach { a -> arr.put(org.json.JSONObject().put("id", a.id).put("hour", a.hour).put("minute", a.minute).put("label", a.label).put("description", a.description).put("days", a.weekdays.sorted().joinToString(",")).put("date", a.dateMillis ?: -1).put("enabled", a.enabled).put("category", a.category).put("monthlyDay", a.monthlyDay ?: -1)) }
        prefs.edit().putString("entries", arr.toString()).apply()
    }
    private fun loadAlarms() {
        val arr = runCatching { org.json.JSONArray(prefs.getString("entries", "[]")) }.getOrNull() ?: return
        for (i in 0 until arr.length()) runCatching { arr.getJSONObject(i).let { o -> AlarmEntry(o.getInt("id"), o.getInt("hour"), o.getInt("minute"), o.optString("label"), o.optString("description"), o.optString("days").split(",").mapNotNull(String::toIntOrNull).toSet(), o.optLong("date").takeIf { it > 0 }, o.optBoolean("enabled", true), o.optString("category", "Rotina"), o.optInt("monthlyDay", -1).takeIf { it in 1..31 }) } }.getOrNull()?.let { entry ->
            if (entry.monthlyDay == null && entry.weekdays.isEmpty() && entry.dateMillis != null && entry.dateMillis < System.currentTimeMillis()) { alarms.add(entry.copy(enabled = false)) } else { alarms.add(entry); if (entry.enabled) schedule(entry) }
        }
        persist()
    }
    private fun exportAlarms(uri: Uri) {
        val header = listOf("hour", "minute", "label", "description", "weekdays", "dateMillis", "enabled", "monthlyDay")
        val rows = alarms.map { alarm ->
            listOf(
                alarm.hour.toString(),
                alarm.minute.toString(),
                alarm.label,
                alarm.description,
                alarm.weekdays.sorted().joinToString("|"),
                alarm.dateMillis?.toString().orEmpty(),
                alarm.enabled.toString(),
                alarm.monthlyDay?.toString().orEmpty()
            )
        }
        val csv = (listOf(header) + rows).joinToString("\r\n") { row -> row.joinToString(",") { csvField(it) } } + "\r\n"
        runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(csv) } ?: error("Não foi possível abrir o ficheiro.") }
            .onSuccess { showCsvMessage("Exportação concluída", "${alarms.size} alarme(s) exportado(s).") }
            .onFailure { showCsvMessage("Erro ao exportar", it.localizedMessage ?: "Não foi possível guardar o ficheiro.") }
    }

    private fun importAlarms(uri: Uri) {
        val result = runCatching {
            val csv = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("Não foi possível abrir o ficheiro.")
            val rows = parseCsv(csv).filter { row -> row.any(String::isNotBlank) }
            require(rows.isNotEmpty()) { "O ficheiro está vazio." }
            val header = rows.first().map { it.trim().removePrefix("\uFEFF").lowercase(Locale.ROOT) }
            val legacyHeader = listOf("hour", "minute", "label", "description", "weekdays", "datemillis", "enabled")
            val currentHeader = legacyHeader + "monthlyday"
            require(header == legacyHeader || header == currentHeader) {
                "Cabeçalho CSV inválido. Use um ficheiro exportado pela app."
            }
            val imported = rows.drop(1).mapIndexed { index, row ->
                require(row.size == header.size) { "Linha ${index + 2}: número de colunas inválido." }
                val fields = header.zip(row).toMap()
                val hour = fields.getValue("hour").toInt()
                val minute = fields.getValue("minute").toInt()
                val weekdays = fields.getValue("weekdays").split("|").filter(String::isNotBlank).map(String::toInt).toSet()
                val date = fields.getValue("datemillis").takeIf(String::isNotBlank)?.toLong()
                val monthlyDay = fields["monthlyday"]?.takeIf(String::isNotBlank)?.toInt()
                val enabled = fields.getValue("enabled").toBooleanStrict()
                require(hour in 0..23 && minute in 0..59) { "Linha ${index + 2}: hora inválida." }
                require(weekdays.all { it in 1..7 } && weekdays.distinct().size == weekdays.size) {
                    "Linha ${index + 2}: dias da semana inválidos."
                }
                require(monthlyDay == null || monthlyDay in 1..31) { "Linha ${index + 2}: dia do mês inválido." }
                val scheduleModes = listOf(weekdays.isNotEmpty(), date != null, monthlyDay != null).count { it }
                require(scheduleModes == 1) {
                    "Linha ${index + 2}: indique apenas uma recorrência (data, dias da semana ou dia do mês)."
                }
                AlarmEntry(
                    0, hour, minute, fields.getValue("label"), fields.getValue("description"),
                    weekdays, date, enabled, monthlyDay = monthlyDay
                )
            }
            imported
        }
        result.onSuccess { entries ->
            val usedIds = alarms.mapTo(mutableSetOf()) { it.id }
            var nextId = System.currentTimeMillis()
            entries.forEach { entry ->
                var id = (nextId++ and 0x7fffffff).toInt()
                while (id == 0 || id in usedIds) id = (id + 1) and 0x7fffffff
                usedIds.add(id)
                val added = entry.copy(id = id, enabled = entry.enabled && (entry.dateMillis == null || entry.dateMillis >= System.currentTimeMillis()))
                alarms.add(added)
                if (added.enabled) schedule(added)
            }
            persist()
            renderAlarms()
            showCsvMessage("Importação concluída", "${entries.size} alarme(s) importado(s).")
        }.onFailure { showCsvMessage("Erro ao importar", it.localizedMessage ?: "O CSV não é válido.") }
    }

    private fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${value.replace("\"", "\"\"")}\"" else value

    private fun parseCsv(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < input.length) {
            val char = input[i]
            when {
                quoted && char == '"' && i + 1 < input.length && input[i + 1] == '"' -> { field.append('"'); i++ }
                char == '"' -> quoted = !quoted
                !quoted && char == ',' -> { row.add(field.toString()); field.setLength(0) }
                !quoted && (char == '\n' || char == '\r') -> {
                    row.add(field.toString()); field.setLength(0)
                    if (row.any(String::isNotEmpty)) rows.add(row)
                    row = mutableListOf()
                    if (char == '\r' && i + 1 < input.length && input[i + 1] == '\n') i++
                }
                else -> field.append(char)
            }
            i++
        }
        require(!quoted) { "CSV inválido: aspas sem par." }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows
    }

    private fun showCsvMessage(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(AlarmReceiver.CHANNEL_ID, "Alarmes", NotificationManager.IMPORTANCE_HIGH).apply { description = "Notificações dos alarmes agendados" })
    }
}
