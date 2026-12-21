// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.json.*
import org.prismengine.core.LayoutRecipe
import org.prismengine.core.PrismAppearance
import org.prismengine.core.choreography.ChoreographyPresets
import org.prismengine.core.choreography.ChoreographyRecipe

internal val PackJson = Json { prettyPrint = true }
internal val CAPABILITIES = setOf("archetype.layout.v1", "motion.vm.v1", "editor.properties.v1") + SystemCapabilities.ALL
internal val APP_OVERRIDE_DOCUMENTS = EDITABLE_DOCUMENTS + "choreography"
private val PACK_ID = Regex("[a-z][a-z0-9-]{0,63}")
internal val PACKAGE_NAME = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)+")
private val SYSTEM_ICON_RESOURCE = Regex("resources/[0-9a-f]{64}\\.(png|webp)")

enum class ThemeComponent(val document: String) {
    Layout("archetype"),
    Motion("motion"),
    Appearance("tokens"),
}

data class ResolvedPackSlice(
    val layout: LayoutRecipe,
    val motion: CompiledMotion,
    val appearance: PrismAppearance,
    val choreography: ChoreographyRecipe = ChoreographyPresets.FluidMorph,
)

class PrismPack private constructor(
    val manifest: PackManifest,
    internal val documents: Map<String, JsonObject>,
    val properties: List<EditorProperty>,
    private val resources: Map<String, ByteArray>,
    val layout: LayoutRecipe,
    val motion: CompiledMotion,
    val appearance: PrismAppearance,
    internal val appOverrides: Map<String, Map<String, JsonObject>>,
    private val compiledOverrides: Map<String, ResolvedPackSlice>,
    internal val systemDocs: Map<String, JsonObject> = emptyMap(),
    val systemTheme: PrismSystemTheme = PrismSystemTheme(),
    val choreography: ChoreographyRecipe = ChoreographyPresets.FluidMorph,
    /** Non-fatal problems found while compiling the system theme (e.g. reserved capabilities). */
    val warnings: List<String> = emptyList(),
) {
    private val propertyIndex = properties.associateBy { it.id }
    val resourceNames: Set<String> get() = resources.keys.toSet()
    val overriddenPackages: Set<String> get() = compiledOverrides.keys.toSet()
    fun resource(name: String): ByteArray? = resources[name]?.copyOf()

    /**
     * Resolves the effective layout, motion, appearance, and choreography for [packageName].
     * If the pack ships `apps/<packageName>/(archetype|motion|tokens|choreography).json`, those
     * overrides replace the corresponding global sections; un-overridden apps inherit the global theme.
     */
    fun resolveForApp(packageName: String?): ResolvedPackSlice {
        if (packageName != null) {
            compiledOverrides[packageName]?.let { return it }
        }
        return ResolvedPackSlice(layout, motion, appearance, choreography)
    }

    internal fun matches(other: PrismPack): Boolean =
        this === other || (manifest == other.manifest && documents == other.documents &&
            properties == other.properties && resources.keys == other.resources.keys &&
            appOverrides == other.appOverrides && systemDocs == other.systemDocs)

    fun value(id: String): JsonPrimitive = readTarget(documents, propertyIndex.getValue(id).target)

    fun enabled(id: String): Boolean {
        val condition = propertyIndex.getValue(id).dependsOn ?: return true
        return enabled(condition.id) && condition.equals.sameValue(value(condition.id))
    }

    fun withProperty(id: String, value: JsonPrimitive): PrismPack {
        val property = propertyIndex.getValue(id)
        require(enabled(id)) { "Property is disabled: $id" }
        property.validate(value)
        return compile(manifest, writeTarget(documents, property.target, value), properties, resources, appOverrides, systemDocs = systemDocs)
    }

    fun resetProperty(id: String) = withProperty(id, propertyIndex.getValue(id).default)

    /**
     * Attaches a global icon set (see [SystemIconSetImporter]) to this pack.
     *
     * This is the engine-level authoring API behind Prism Studio's "系统图标" import: the pack
     * gains the `system.icons.v1` capability plus a `system/icons.json` document, and the bitmaps
     * are content-addressed like every other pack resource. The privileged bridge then stages
     * `system_map.json` / `launcher_map.json` for `PrismIconRegistry` (framework drawables) and
     * `PrismLauncherIcons` (desktop icons) to consume.
     */
    fun withSystemIcons(icons: SystemIconsSpec, extraResources: Map<String, ByteArray>): PrismPack {
        require(icons.system.isNotEmpty() || icons.launcher.isNotEmpty()) { "System icon set is empty" }
        require(extraResources.keys.all { SYSTEM_ICON_RESOURCE.matches(it) }) { "Invalid system icon resource" }
        for ((name, bytes) in extraResources) {
            require(resources[name]?.contentEquals(bytes) ?: true) { "Conflicting system icon resource: $name" }
        }
        val document = PackJson.encodeToJsonElement(SystemIconsSpec.serializer(), icons).jsonObject
        return compile(
            manifest.copy(capabilities = manifest.capabilities + SystemCapabilities.ICONS),
            documents,
            properties,
            resources + extraResources,
            appOverrides,
            systemDocs = systemDocs + ("icons" to document),
        )
    }

    /** Removes the global icon set, restoring every system drawable / launcher icon to stock. */
    fun withoutSystemIcons(): PrismPack {
        if ("icons" !in systemDocs && SystemCapabilities.ICONS !in manifest.capabilities) return this
        return compile(
            manifest.copy(capabilities = manifest.capabilities - SystemCapabilities.ICONS),
            documents,
            properties,
            resources,
            appOverrides,
            systemDocs = systemDocs - "icons",
        )
    }

    /**
     * Attaches or replaces a validated `system/<docName>.json` document and ensures the
     * corresponding `system.<docName>.v1` capability is declared on the manifest.
     */
    fun withSystemDoc(docName: String, document: JsonObject): PrismPack {
        require(docName in SYSTEM_DOCUMENTS) { "Unknown system document: $docName" }
        val capability = "system.$docName.v1"
        require(capability in SystemCapabilities.ALL) { "Unknown system capability: $capability" }
        return compile(
            manifest.copy(capabilities = manifest.capabilities + capability),
            documents,
            properties,
            resources,
            appOverrides,
            systemDocs = systemDocs + (docName to document),
        )
    }

    fun withComponentFrom(component: ThemeComponent, donor: PrismPack): PrismPack {
        val docKey = component.document
        val mergedDocs = documents.toMutableMap().apply {
            this[docKey] = donor.documents.getValue(docKey)
        }
        val prefix = "$docKey."
        val mergedProperties = properties.filterNot { it.target.startsWith(prefix) } +
            donor.properties.filter { it.target.startsWith(prefix) }
        val mergedResources = if (component == ThemeComponent.Appearance) {
            resources + donor.resources
        } else {
            resources
        }
        val mergedManifest = manifest.copy(
            capabilities = manifest.capabilities + donor.manifest.capabilities,
        )
        return compile(
            mergedManifest,
            mergedDocs,
            mergedProperties,
            mergedResources,
            appOverrides,
            systemDocs = systemDocs,
        )
    }

    internal fun forEachResource(action: (String, ByteArray) -> Unit) {
        resources.toSortedMap().forEach(action)
    }

    internal fun forEachSystemDoc(action: (String, JsonObject) -> Unit) {
        systemDocs.toSortedMap().forEach(action)
    }

    internal fun forEachAppOverride(action: (String, String, JsonObject) -> Unit) {
        appOverrides.toSortedMap().forEach { (pkg, docs) ->
            docs.toSortedMap().forEach { (doc, obj) -> action(pkg, doc, obj) }
        }
    }

    companion object {
        internal fun compile(
            manifest: PackManifest,
            documents: Map<String, JsonObject>,
            properties: List<EditorProperty>,
            resources: Map<String, ByteArray>,
            appOverrides: Map<String, Map<String, JsonObject>> = emptyMap(),
            verifyDefaults: Boolean = false,
            systemDocs: Map<String, JsonObject> = emptyMap(),
        ): PrismPack {
            require(manifest.formatVersion == 1 && manifest.engineMinVersion in 1..ENGINE_VERSION) {
                "Unsupported Prism format or engine version"
            }
            require(PACK_ID.matches(manifest.id) && manifest.version >= 1 &&
                manifest.name.length in 1..120 && manifest.author.length in 1..120 && manifest.license.length in 80.let { 1..it })
            val unknown = manifest.capabilities - CAPABILITIES
            require(unknown.isEmpty()) { "Unsupported required capabilities: ${unknown.sorted().joinToString()}" }
            val required = setOf("archetype.layout.v1", "motion.vm.v1")
            require(manifest.capabilities.containsAll(required)) { "Missing core capabilities" }
            require(properties.isEmpty() || "editor.properties.v1" in manifest.capabilities)
            require(documents.keys == EDITABLE_DOCUMENTS)
            validateProperties(properties, documents)
            fun layout(trees: Map<String, JsonObject>) =
                PackJson.decodeStrict<ArchetypeContract>(trees.getValue("archetype")).compile()
            fun motion(trees: Map<String, JsonObject>) =
                PackJson.decodeStrict<MotionContract>(trees.getValue("motion")).compile()
            fun verifyFontResources(appearance: PrismAppearance) {
                for (spec in listOf(appearance.font, appearance.displayFont, appearance.iconFont)) {
                    if (spec.startsWith("resources/")) {
                        require(spec in resources) { "Missing referenced font resource: $spec" }
                    }
                }
            }
            fun appearance(trees: Map<String, JsonObject>) =
                PackJson.decodeStrict<TokensContract>(trees.getValue("tokens")).compile().also(::verifyFontResources)
            if (verifyDefaults) {
                for (property in properties) {
                    val values = listOf(property.default) + property.options + listOfNotNull(
                        property.min?.let { if (property.type == PropertyType.Integer) JsonPrimitive(it.toInt()) else JsonPrimitive(it) },
                        property.max?.let { if (property.type == PropertyType.Integer) JsonPrimitive(it.toInt()) else JsonPrimitive(it) },
                        (property.type == PropertyType.Toggle).takeIf { it }?.let {
                            JsonPrimitive(!property.default.boolean)
                        },
                    )
                    values.distinct().forEach { value ->
                        property.validate(value)
                        val edited = writeTarget(documents, property.target, value)
                        when (property.target.substringBefore('.')) {
                            "archetype" -> layout(edited)
                            "motion" -> motion(edited)
                            "tokens" -> appearance(edited)
                        }
                    }
                }
            }
            val globalLayout = layout(documents)
            val globalMotion = motion(documents)
            val globalAppearance = appearance(documents)
            require(systemDocs.keys.all { it in SYSTEM_DOCUMENTS }) { "Unknown system document" }
            val systemTheme = compileSystemTheme(systemDocs, manifest.capabilities, resources)
            val globalChoreography = systemTheme.choreography?.let { compileChoreography(it, resources) }
                ?: ChoreographyPresets.FluidMorph
            val compiledOverrides = appOverrides.mapValues { (pkg, overrides) ->
                require(PACKAGE_NAME.matches(pkg)) { "Invalid app override package name: $pkg" }
                require(overrides.isNotEmpty() && overrides.keys.all { it in APP_OVERRIDE_DOCUMENTS }) {
                    "Invalid app override documents for $pkg"
                }
                ResolvedPackSlice(
                    layout = overrides["archetype"]?.let { PackJson.decodeStrict<ArchetypeContract>(it).compile() } ?: globalLayout,
                    motion = overrides["motion"]?.let { PackJson.decodeStrict<MotionContract>(it).compile() } ?: globalMotion,
                    appearance = overrides["tokens"]?.let {
                        PackJson.decodeStrict<TokensContract>(it).compile().also(::verifyFontResources)
                    } ?: globalAppearance,
                    choreography = overrides["choreography"]?.let {
                        compileChoreography(PackJson.decodeStrict<SystemChoreographySpec>(it), resources)
                    } ?: globalChoreography,
                )
            }
            val warnings = SystemCapabilities.reservedWarnings(manifest.capabilities)
            return PrismPack(
                manifest, documents, properties, resources,
                globalLayout, globalMotion, globalAppearance,
                appOverrides, compiledOverrides, systemDocs, systemTheme, globalChoreography, warnings,
            )
        }
    }
}
