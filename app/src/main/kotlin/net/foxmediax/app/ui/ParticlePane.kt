package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import net.foxmediax.app.particles.ParticleDefinition
import net.foxmediax.app.particles.ParticleEmitterLifetimeMode
import net.foxmediax.app.particles.ParticleRateMode
import net.foxmediax.app.particles.ParticleShapeKind
import net.foxmediax.app.particles.ParticleStore
import java.io.File
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.abs

@Composable
fun ParticlePane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        ParticleStore(projectRoot)
    }

    var particles by remember(projectRoot) {
        mutableStateOf(emptyList<ParticleDefinition>())
    }

    var selectedIdentifier by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var definition by remember(projectRoot) {
        mutableStateOf<ParticleDefinition?>(null)
    }

    var isNew by remember(projectRoot) {
        mutableStateOf(false)
    }

    var status by remember(projectRoot) {
        mutableStateOf("Редактор частиц готов.")
    }

    var statusIsError by remember(projectRoot) {
        mutableStateOf(false)
    }

    var showCreateDialog by remember {
        mutableStateOf(false)
    }

    var showDeleteDialog by remember {
        mutableStateOf(false)
    }

    var newParticleId by remember {
        mutableStateOf("")
    }

    fun setStatus(
        message: String,
        error: Boolean = false
    ) {
        status = message
        statusIsError = error
    }

    fun reloadData(
        preferredIdentifier: String? = selectedIdentifier
    ) {
        try {
            particles = store.list()

            val selected = particles.firstOrNull {
                it.identifier == preferredIdentifier
            } ?: particles.firstOrNull()

            definition = selected
            selectedIdentifier = selected?.identifier
            isNew = false

            setStatus(
                "Загружено эффектов частиц: ${particles.size}."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось загрузить частицы: ${error.message}",
                true
            )
        }
    }

    LaunchedEffect(projectRoot) {
        reloadData()
    }

    fun updateDefinition(
        transform: (ParticleDefinition) -> ParticleDefinition
    ) {
        val current = definition ?: return
        definition = transform(current)
    }

    fun chooseParticle(
        identifier: String
    ) {
        val selected = particles.firstOrNull {
            it.identifier == identifier
        } ?: return

        definition = selected
        selectedIdentifier = selected.identifier
        isNew = false

        setStatus(
            "Выбран эффект: ${selected.identifier}"
        )
    }

    fun createParticle() {
        val id = newParticleId.trim()
            .lowercase(Locale.ROOT)

        val created = ParticleDefinition.create(id)

        if (!ParticleDefinition.isValidIdentifier(created.identifier)) {
            setStatus(
                "Некорректный ID. Используй формат namespace:name " +
                        "или короткое имя без namespace.",
                true
            )
            return
        }

        if (particles.any { it.identifier == created.identifier }) {
            setStatus(
                "Эффект '${created.identifier}' уже существует.",
                true
            )
            return
        }

        definition = created
        selectedIdentifier = created.identifier
        isNew = true

        showCreateDialog = false
        newParticleId = ""

        setStatus(
            "Создан черновик эффекта. Настрой параметры и нажми «Сохранить»."
        )
    }

    fun saveParticle() {
        val current = definition ?: return

        val issues = current.validationIssues()

        if (issues.isNotEmpty()) {
            setStatus(
                "Сохранение отменено: ${issues.joinToString(" ")}",
                true
            )
            return
        }

        try {
            val saved = store.save(current)

            definition = saved
            selectedIdentifier = saved.identifier
            isNew = false

            particles = store.list()

            setStatus(
                "Эффект сохранён: particles/${saved.sourceRelativePath}"
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения эффекта: ${error.message}",
                true
            )
        }
    }

    fun deleteParticle() {
        val current = definition ?: return

        try {
            if (isNew) {
                reloadData()
                setStatus("Создание эффекта отменено.")
            } else {
                val deleted = store.delete(current)

                particles = store.list()

                val selected = particles.firstOrNull()

                definition = selected
                selectedIdentifier = selected?.identifier
                isNew = false

                if (deleted) {
                    setStatus(
                        "Эффект '${current.identifier}' удалён."
                    )
                } else {
                    setStatus(
                        "Эффект '${current.identifier}' уже отсутствует.",
                        true
                    )
                }
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка удаления эффекта: ${error.message}",
                true
            )
        }

        showDeleteDialog = false
    }

    val current = definition

    val validationIssues = remember(definition) {
        definition?.validationIssues().orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            // =====================================================
            // PARTICLE LIST
            // =====================================================

            Column(
                modifier = Modifier
                    .width(235.dp)
                    .fillMaxHeight()
                    .background(
                        StudioColors.Surface,
                        RoundedCornerShape(10.dp)
                    )
                    .border(
                        1.dp,
                        StudioColors.Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Эффекты частиц",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    TextButton(
                        onClick = {
                            newParticleId = ""
                            showCreateDialog = true
                        }
                    ) {
                        Text("+")
                    }
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Spacer(Modifier.height(8.dp))

                if (particles.isEmpty() && !isNew) {
                    Text(
                        "В проекте пока нет эффектов.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    particles.forEach { particle ->
                        val selected =
                            particle.identifier == selectedIdentifier && !isNew

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selected) {
                                        StudioColors.AccentSoft
                                    } else {
                                        StudioColors.SurfaceAlt
                                    },
                                    RoundedCornerShape(7.dp)
                                )
                                .clickable {
                                    chooseParticle(particle.identifier)
                                }
                                .padding(9.dp)
                        ) {
                            Text(
                                particle.identifier,
                                color = if (selected) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.Text
                                },
                                style = MaterialTheme.typography.labelLarge
                            )

                            Text(
                                particle.shapeKind.displayName(),
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            Text(
                                particle.rateMode.displayName(),
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    if (isNew && current != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    StudioColors.AccentSoft,
                                    RoundedCornerShape(7.dp)
                                )
                                .padding(9.dp)
                        ) {
                            Text(
                                current.identifier,
                                color = StudioColors.AccentHover,
                                style = MaterialTheme.typography.labelLarge
                            )

                            Text(
                                "Новый эффект",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        reloadData()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Обновить список")
                }
            }

            // =====================================================
            // PREVIEW
            // =====================================================

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        StudioColors.Surface,
                        RoundedCornerShape(10.dp)
                    )
                    .border(
                        1.dp,
                        StudioColors.Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Предпросмотр",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        current?.rateMode?.displayName() ?: "Нет эффекта",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Spacer(Modifier.height(10.dp))

                if (current == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Создай эффект или выбери существующий из списка.",
                            color = StudioColors.TextMuted
                        )
                    }
                } else {
                    ParticlePreview(
                        definition = current,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ParticlePreviewStat(
                            label = "Эмиссия",
                            value = when (current.rateMode) {
                                ParticleRateMode.BURST ->
                                    "${current.particleCount} частиц"

                                ParticleRateMode.STEADY ->
                                    "${current.spawnRate}/сек"
                            },
                            modifier = Modifier.weight(1f)
                        )

                        ParticlePreviewStat(
                            label = "Время жизни",
                            value = "${current.particleLifetime} сек",
                            modifier = Modifier.weight(1f)
                        )

                        ParticlePreviewStat(
                            label = "Размер",
                            value = "${current.sizeX} × ${current.sizeY}",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Text(
                        "Предпросмотр схематический. Итоговое поведение эффекта " +
                                "проверяется в Minecraft.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // =====================================================
            // INSPECTOR
            // =====================================================

            Column(
                modifier = Modifier
                    .width(365.dp)
                    .fillMaxHeight()
                    .background(
                        StudioColors.Surface,
                        RoundedCornerShape(10.dp)
                    )
                    .border(
                        1.dp,
                        StudioColors.Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Параметры",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    Button(
                        enabled = current != null,
                        onClick = ::saveParticle
                    ) {
                        Text("Сохранить")
                    }
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                if (current == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Выбери эффект, чтобы изменить его параметры.",
                            color = StudioColors.TextMuted
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        // =====================================================
                        // BASIC
                        // =====================================================

                        ParticleSection("Основные параметры") {
                            OutlinedTextField(
                                value = current.identifier,
                                onValueChange = {},
                                readOnly = true,
                                modifier = Modifier.fillMaxWidth(),
                                label = {
                                    Text("Identifier")
                                },
                                singleLine = true
                            )

                            ParticleTextInput(
                                label = "Material",
                                value = current.material,
                                fieldKey = "${current.identifier}.material",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(material = value)
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Texture",
                                value = current.texture,
                                fieldKey = "${current.identifier}.texture",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(texture = value)
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // =====================================================
                        // EMISSION
                        // =====================================================

                        ParticleSection("Эмиссия") {
                            ParticleEnumField(
                                label = "Режим эмиссии",
                                value = current.rateMode,
                                options = ParticleRateMode.values().toList(),
                                displayName = { it.displayName() },
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(rateMode = value)
                                    }
                                }
                            )

                            if (current.rateMode == ParticleRateMode.BURST) {
                                ParticleIntInput(
                                    label = "Количество частиц",
                                    fieldKey = "${current.identifier}.particleCount",
                                    value = current.particleCount,
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(particleCount = value)
                                        }
                                    }
                                )
                            } else {
                                ParticleFloatInput(
                                    label = "Частота появления",
                                    fieldKey = "${current.identifier}.spawnRate",
                                    value = current.spawnRate,
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(spawnRate = value)
                                        }
                                    }
                                )

                                ParticleIntInput(
                                    label = "Максимум частиц",
                                    fieldKey = "${current.identifier}.maxParticles",
                                    value = current.maxParticles,
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(maxParticles = value)
                                        }
                                    }
                                )
                            }

                            ParticleEnumField(
                                label = "Жизненный цикл эмиттера",
                                value = current.emitterLifetimeMode,
                                options = ParticleEmitterLifetimeMode.values().toList(),
                                displayName = { it.displayName() },
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(emitterLifetimeMode = value)
                                    }
                                }
                            )

                            ParticleFloatInput(
                                label = "Время активности (сек)",
                                fieldKey = "${current.identifier}.emitterActiveTime",
                                value = current.emitterActiveTime,
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(emitterActiveTime = value)
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // =====================================================
                        // EMITTER SHAPE
                        // =====================================================

                        ParticleSection("Форма эмиттера") {
                            ParticleEnumField(
                                label = "Форма",
                                value = current.shapeKind,
                                options = ParticleShapeKind.values().toList(),
                                displayName = { it.displayName() },
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(shapeKind = value)
                                    }
                                }
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "Offset X",
                                    fieldKey = "${current.identifier}.offsetX",
                                    value = current.offsetX,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(offsetX = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "Offset Y",
                                    fieldKey = "${current.identifier}.offsetY",
                                    value = current.offsetY,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(offsetY = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "Offset Z",
                                    fieldKey = "${current.identifier}.offsetZ",
                                    value = current.offsetZ,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(offsetZ = value)
                                        }
                                    }
                                )
                            }

                            when (current.shapeKind) {
                                ParticleShapeKind.POINT -> {
                                    Text(
                                        "Точечный эмиттер создаёт частицы из одной позиции.",
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                ParticleShapeKind.BOX -> {
                                    Text(
                                        "Половина размера области по каждой оси.",
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        ParticleFloatInput(
                                            label = "Half X",
                                            fieldKey = "${current.identifier}.halfWidth",
                                            value = current.halfWidth,
                                            modifier = Modifier.weight(1f),
                                            onValueChange = { value ->
                                                updateDefinition {
                                                    it.copy(halfWidth = value)
                                                }
                                            }
                                        )

                                        ParticleFloatInput(
                                            label = "Half Y",
                                            fieldKey = "${current.identifier}.halfHeight",
                                            value = current.halfHeight,
                                            modifier = Modifier.weight(1f),
                                            onValueChange = { value ->
                                                updateDefinition {
                                                    it.copy(halfHeight = value)
                                                }
                                            }
                                        )

                                        ParticleFloatInput(
                                            label = "Half Z",
                                            fieldKey = "${current.identifier}.halfDepth",
                                            value = current.halfDepth,
                                            modifier = Modifier.weight(1f),
                                            onValueChange = { value ->
                                                updateDefinition {
                                                    it.copy(halfDepth = value)
                                                }
                                            }
                                        )
                                    }
                                }

                                ParticleShapeKind.SPHERE,
                                ParticleShapeKind.DISC -> {
                                    ParticleFloatInput(
                                        label = "Радиус",
                                        fieldKey = "${current.identifier}.shapeRadius",
                                        value = current.shapeRadius,
                                        onValueChange = { value ->
                                            updateDefinition {
                                                it.copy(shapeRadius = value)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // =====================================================
                        // PARTICLE LIFETIME AND MOTION
                        // =====================================================

                        ParticleSection("Время жизни и движение") {
                            ParticleFloatInput(
                                label = "Время жизни частицы (сек)",
                                fieldKey = "${current.identifier}.particleLifetime",
                                value = current.particleLifetime,
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(particleLifetime = value)
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Molang: время жизни",
                                value = current.particleLifetimeExpression.orEmpty(),
                                fieldKey = "${current.identifier}.particleLifetimeExpression",
                                placeholder = "query.life_time + 1.0",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            particleLifetimeExpression =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )

                            ParticleFloatInput(
                                label = "Начальная скорость",
                                fieldKey = "${current.identifier}.initialSpeed",
                                value = current.initialSpeed,
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(initialSpeed = value)
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Molang: скорость",
                                value = current.initialSpeedExpression.orEmpty(),
                                fieldKey = "${current.identifier}.initialSpeedExpression",
                                placeholder = "math.random(1.0, 3.0)",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            initialSpeedExpression =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )

                            Text(
                                "Ускорение",
                                color = StudioColors.Text,
                                style = MaterialTheme.typography.labelLarge
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "X",
                                    fieldKey = "${current.identifier}.accelerationX",
                                    value = current.accelerationX,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(accelerationX = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "Y",
                                    fieldKey = "${current.identifier}.accelerationY",
                                    value = current.accelerationY,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(accelerationY = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "Z",
                                    fieldKey = "${current.identifier}.accelerationZ",
                                    value = current.accelerationZ,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(accelerationZ = value)
                                        }
                                    }
                                )
                            }

                            ParticleTextInput(
                                label = "Molang: ускорение X",
                                value = current.accelerationExpressionX.orEmpty(),
                                fieldKey = "${current.identifier}.accelerationExpressionX",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            accelerationExpressionX =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Molang: ускорение Y",
                                value = current.accelerationExpressionY.orEmpty(),
                                fieldKey = "${current.identifier}.accelerationExpressionY",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            accelerationExpressionY =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Molang: ускорение Z",
                                value = current.accelerationExpressionZ.orEmpty(),
                                fieldKey = "${current.identifier}.accelerationExpressionZ",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            accelerationExpressionZ =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // =====================================================
                        // SIZE
                        // =====================================================

                        ParticleSection("Внешний вид и размер") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "Размер X",
                                    fieldKey = "${current.identifier}.sizeX",
                                    value = current.sizeX,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(sizeX = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "Размер Y",
                                    fieldKey = "${current.identifier}.sizeY",
                                    value = current.sizeY,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(sizeY = value)
                                        }
                                    }
                                )
                            }

                            ParticleTextInput(
                                label = "Molang: размер X",
                                value = current.sizeExpressionX.orEmpty(),
                                fieldKey = "${current.identifier}.sizeExpressionX",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            sizeExpressionX =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Molang: размер Y",
                                value = current.sizeExpressionY.orEmpty(),
                                fieldKey = "${current.identifier}.sizeExpressionY",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(
                                            sizeExpressionY =
                                                value.takeIf(String::isNotBlank)
                                        )
                                    }
                                }
                            )

                            ParticleTextInput(
                                label = "Facing camera mode",
                                value = current.facingMode,
                                fieldKey = "${current.identifier}.facingMode",
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(facingMode = value)
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // =====================================================
                        // UV
                        // =====================================================

                        ParticleSection("Текстура и UV") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "UV X",
                                    fieldKey = "${current.identifier}.uvX",
                                    value = current.uvX,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(uvX = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "UV Y",
                                    fieldKey = "${current.identifier}.uvY",
                                    value = current.uvY,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(uvY = value)
                                        }
                                    }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "UV ширина",
                                    fieldKey = "${current.identifier}.uvWidth",
                                    value = current.uvWidth,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(uvWidth = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "UV высота",
                                    fieldKey = "${current.identifier}.uvHeight",
                                    value = current.uvHeight,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(uvHeight = value)
                                        }
                                    }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "Текстура W",
                                    fieldKey = "${current.identifier}.textureWidth",
                                    value = current.textureWidth,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(textureWidth = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "Текстура H",
                                    fieldKey = "${current.identifier}.textureHeight",
                                    value = current.textureHeight,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(textureHeight = value)
                                        }
                                    }
                                )
                            }
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // =====================================================
// COLOR
// =====================================================

                        ParticleSection("Цвет и прозрачность") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                ParticleFloatInput(
                                    label = "R",
                                    fieldKey = "${current.identifier}.colorR",
                                    value = current.colorR,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(colorR = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "G",
                                    fieldKey = "${current.identifier}.colorG",
                                    value = current.colorG,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(colorG = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "B",
                                    fieldKey = "${current.identifier}.colorB",
                                    value = current.colorB,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(colorB = value)
                                        }
                                    }
                                )

                                ParticleFloatInput(
                                    label = "A",
                                    fieldKey = "${current.identifier}.colorA",
                                    value = current.colorA,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        updateDefinition {
                                            it.copy(colorA = value)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // =====================================================
                // VALIDATION AND DELETE
                // =====================================================

                if (current != null) {
                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    if (validationIssues.isEmpty()) {
                        Text(
                            "Проверка: ошибок нет.",
                            color = StudioColors.Success,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text(
                            "Проверка данных",
                            color = StudioColors.Error,
                            style = MaterialTheme.typography.labelLarge
                        )

                        validationIssues.take(4).forEach { issue ->
                            Text(
                                "• $issue",
                                color = StudioColors.Error,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        if (validationIssues.size > 4) {
                            Text(
                                "И ещё ошибок: ${validationIssues.size - 4}",
                                color = StudioColors.Error,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            showDeleteDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (isNew) "Отменить создание" else "Удалить эффект",
                            color = StudioColors.Error
                        )
                    }
                }
            }
        }

        // =====================================================
        // STATUS BAR
        // =====================================================

        Spacer(Modifier.height(8.dp))

        Text(
            status,
            color = if (statusIsError) {
                StudioColors.Error
            } else {
                StudioColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    StudioColors.Surface,
                    RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }

    // =====================================================
    // CREATE DIALOG
    // =====================================================

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
            },
            title = {
                Text("Новый эффект частиц")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newParticleId,
                        onValueChange = {
                            newParticleId = it.lowercase(Locale.ROOT)
                        },
                        label = {
                            Text("ID эффекта")
                        },
                        placeholder = {
                            Text("smoke или my_pack:smoke")
                        },
                        singleLine = true
                    )

                    Text(
                        "Без namespace будет использован scriptfx. " +
                                "Разрешён формат namespace:name.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::createParticle
                ) {
                    Text("Создать")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // =====================================================
    // DELETE DIALOG
    // =====================================================

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                showDeleteDialog = false
            },
            title = {
                Text(
                    if (isNew) {
                        "Отменить создание?"
                    } else {
                        "Удалить эффект?"
                    }
                )
            },
            text = {
                Text(
                    if (isNew) {
                        "Несохранённые изменения будут потеряны."
                    } else {
                        "Файл эффекта будет удалён из папки particles текущего проекта."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::deleteParticle
                ) {
                    Text("Подтвердить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun ParticlePreview(
    definition: ParticleDefinition,
    modifier: Modifier = Modifier
) {
    val particleColor = Color(
        red = definition.colorR.finiteOr(1f).coerceIn(0f, 1f),
        green = definition.colorG.finiteOr(1f).coerceIn(0f, 1f),
        blue = definition.colorB.finiteOr(1f).coerceIn(0f, 1f),
        alpha = definition.colorA.finiteOr(1f).coerceIn(0f, 1f)
    )

    Canvas(
        modifier = modifier
            .background(
                StudioColors.SurfaceAlt,
                RoundedCornerShape(8.dp)
            )
    ) {
        drawRect(
            color = StudioColors.SurfaceAlt,
            size = size
        )

        val gridStep = 28f

        var gridX = 0f
        while (gridX < size.width) {
            drawLine(
                color = StudioColors.Border.copy(alpha = 0.45f),
                start = Offset(gridX, 0f),
                end = Offset(gridX, size.height),
                strokeWidth = 1f
            )
            gridX += gridStep
        }

        var gridY = 0f
        while (gridY < size.height) {
            drawLine(
                color = StudioColors.Border.copy(alpha = 0.45f),
                start = Offset(0f, gridY),
                end = Offset(size.width, gridY),
                strokeWidth = 1f
            )
            gridY += gridStep
        }

        val center = Offset(
            x = size.width / 2f,
            y = size.height * 0.58f
        )

        val scale = (
                min(size.width, size.height) / 12f
                ).coerceIn(5f, 28f)

        val offsetX = definition.offsetX.finiteOr(0f)
        val offsetY = definition.offsetY.finiteOr(0f)
        val emitterCenter = Offset(
            x = center.x + (offsetX * scale).coerceIn(
                -size.width * 0.3f,
                size.width * 0.3f
            ),
            y = center.y - (offsetY * scale).coerceIn(
                -size.height * 0.3f,
                size.height * 0.3f
            )
        )

        // Axes.
        drawLine(
            color = Color(0xFFB36B6B).copy(alpha = 0.65f),
            start = Offset(0f, emitterCenter.y),
            end = Offset(size.width, emitterCenter.y),
            strokeWidth = 1.2f
        )

        drawLine(
            color = Color(0xFF6DAD82).copy(alpha = 0.65f),
            start = Offset(emitterCenter.x, 0f),
            end = Offset(emitterCenter.x, size.height),
            strokeWidth = 1.2f
        )

        // Emitter shape.
        when (definition.shapeKind) {
            ParticleShapeKind.POINT -> {
                drawCircle(
                    color = StudioColors.Accent,
                    radius = 6f,
                    center = emitterCenter
                )
            }

            ParticleShapeKind.BOX -> {
                val maxHalfWidth = (size.width * 0.3f).coerceAtLeast(4f)
                val maxHalfHeight = (size.height * 0.3f).coerceAtLeast(4f)

                val halfWidth = (
                        definition.halfWidth.finiteOr(0.5f) * scale
                        ).coerceIn(4f, maxHalfWidth)

                val halfHeight = (
                        definition.halfHeight.finiteOr(0.5f) * scale
                        ).coerceIn(4f, maxHalfHeight)

                drawRect(
                    color = StudioColors.Accent.copy(alpha = 0.3f),
                    topLeft = Offset(
                        emitterCenter.x - halfWidth,
                        emitterCenter.y - halfHeight
                    ),
                    size = Size(
                        halfWidth * 2f,
                        halfHeight * 2f
                    )
                )

                drawRect(
                    color = StudioColors.Accent,
                    topLeft = Offset(
                        emitterCenter.x - halfWidth,
                        emitterCenter.y - halfHeight
                    ),
                    size = Size(
                        halfWidth * 2f,
                        halfHeight * 2f
                    ),
                    style = Stroke(width = 2f)
                )
            }

            ParticleShapeKind.SPHERE -> {
                val radius = (
                        definition.shapeRadius.finiteOr(1f) * scale
                        ).coerceIn(
                        4f,
                        (min(size.width, size.height) * 0.3f).coerceAtLeast(4f)
                    )

                drawCircle(
                    color = StudioColors.Accent.copy(alpha = 0.18f),
                    radius = radius,
                    center = emitterCenter
                )

                drawCircle(
                    color = StudioColors.Accent,
                    radius = radius,
                    center = emitterCenter,
                    style = Stroke(width = 2f)
                )
            }

            ParticleShapeKind.DISC -> {
                val radius = (
                        definition.shapeRadius.finiteOr(1f) * scale
                        ).coerceIn(
                        4f,
                        (min(size.width, size.height) * 0.3f).coerceAtLeast(4f)
                    )

                drawOval(
                    color = StudioColors.Accent.copy(alpha = 0.18f),
                    topLeft = Offset(
                        emitterCenter.x - radius,
                        emitterCenter.y - radius * 0.35f
                    ),
                    size = Size(
                        radius * 2f,
                        radius * 0.7f
                    )
                )

                drawOval(
                    color = StudioColors.Accent,
                    topLeft = Offset(
                        emitterCenter.x - radius,
                        emitterCenter.y - radius * 0.35f
                    ),
                    size = Size(
                        radius * 2f,
                        radius * 0.7f
                    ),
                    style = Stroke(width = 2f)
                )
            }
        }

        // Схематичное облако частиц.
        val requestedCount = when (definition.rateMode) {
            ParticleRateMode.BURST -> definition.particleCount
            ParticleRateMode.STEADY -> definition.maxParticles
        }

        val visibleCount = requestedCount.coerceIn(1, 72)

        val spreadX = when (definition.shapeKind) {
            ParticleShapeKind.POINT -> scale * 1.5f
            ParticleShapeKind.BOX ->
                max(scale, definition.halfWidth.finiteOr(0.5f) * scale)

            ParticleShapeKind.SPHERE,
            ParticleShapeKind.DISC ->
                max(scale, definition.shapeRadius.finiteOr(1f) * scale)
        }.coerceAtMost(size.width * 0.28f)

        val spreadY = when (definition.shapeKind) {
            ParticleShapeKind.POINT -> scale * 3f
            ParticleShapeKind.BOX ->
                max(scale, definition.halfHeight.finiteOr(0.5f) * scale)

            ParticleShapeKind.SPHERE,
            ParticleShapeKind.DISC ->
                max(scale, definition.shapeRadius.finiteOr(1f) * scale)
        }.coerceAtMost(size.height * 0.25f)

        val particleRadius = (
                (definition.sizeX.finiteOr(0.25f) +
                        definition.sizeY.finiteOr(0.25f)) *
                        scale *
                        0.22f
                ).coerceIn(2f, 10f)

        repeat(visibleCount) { index ->
            val angle = index * 2.3999632f
            val ring = ((index % 9) + 1) / 9f
            val heightProgress = (index % 13) / 13f

            val x = emitterCenter.x +
                    cos(angle) * spreadX * ring

            val y = emitterCenter.y -
                    heightProgress * size.height * 0.4f -
                    abs(sin(angle)) * spreadY * ring

            drawCircle(
                color = particleColor.copy(
                    alpha = particleColor.alpha *
                            (1f - heightProgress * 0.35f)
                ),
                radius = particleRadius * (1f - heightProgress * 0.25f),
                center = Offset(
                    x = x.coerceIn(2f, size.width - 2f),
                    y = y.coerceIn(2f, size.height - 2f)
                )
            )
        }
    }
}

@Composable
private fun ParticlePreviewStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(
                StudioColors.SurfaceAlt,
                RoundedCornerShape(7.dp)
            )
            .padding(9.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Spacer(Modifier.height(3.dp))

        Text(
            value,
            color = StudioColors.Text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun ParticleSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        content()
    }
}

@Composable
private fun <T> ParticleEnumField(
    label: String,
    value: T,
    options: List<T>,
    displayName: (T) -> String,
    onValueChange: (T) -> Unit
) {
    var expanded by remember(label) {
        mutableStateOf(false)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Box {
            OutlinedButton(
                onClick = {
                    expanded = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    displayName(value),
                    modifier = Modifier.weight(1f)
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = {
                    expanded = false
                }
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(displayName(option))
                        },
                        onClick = {
                            expanded = false
                            onValueChange(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
@Suppress("UNUSED_PARAMETER")
private fun ParticleTextInput(
    label: String,
    value: String,
    fieldKey: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = {
            Text(label)
        },
        placeholder = {
            if (placeholder != null) {
                Text(placeholder)
            }
        },
        singleLine = true
    )
}

@Composable
private fun ParticleFloatInput(
    label: String,
    fieldKey: String,
    value: Float,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit
) {
    var text by remember(fieldKey) {
        mutableStateOf(value.toString())
    }

    LaunchedEffect(fieldKey, value) {
        if (text.toFloatOrNull() != value) {
            text = value.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next

            next.trim()
                .toFloatOrNull()
                ?.takeIf { it.isFinite() }
                ?.let(onValueChange)
        },
        modifier = modifier,
        label = {
            Text(label)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal
        )
    )
}

@Composable
private fun ParticleIntInput(
    label: String,
    fieldKey: String,
    value: Int,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onValueChange: (Int) -> Unit
) {
    var text by remember(fieldKey) {
        mutableStateOf(value.toString())
    }

    LaunchedEffect(fieldKey, value) {
        if (text.toIntOrNull() != value) {
            text = value.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next
            next.trim()
                .toIntOrNull()
                ?.let(onValueChange)
        },
        modifier = modifier,
        label = {
            Text(label)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number
        )
    )
}

private fun Float.finiteOr(
    fallback: Float
): Float =
    if (isFinite()) this else fallback

private fun ParticleRateMode.displayName(): String =
    when (this) {
        ParticleRateMode.BURST -> "Burst — выброс"
        ParticleRateMode.STEADY -> "Steady — постоянная эмиссия"
    }

private fun ParticleEmitterLifetimeMode.displayName(): String =
    when (this) {
        ParticleEmitterLifetimeMode.ONCE -> "Однократный"
        ParticleEmitterLifetimeMode.LOOPING -> "Циклический"
    }

private fun ParticleShapeKind.displayName(): String =
    when (this) {
        ParticleShapeKind.POINT -> "Point — точка"
        ParticleShapeKind.BOX -> "Box — область"
        ParticleShapeKind.SPHERE -> "Sphere — сфера"
        ParticleShapeKind.DISC -> "Disc — диск"
    }