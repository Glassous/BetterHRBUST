package com.glassous.betterhrbust.core.datastore

/** Stable keys are shared with Web and independent of brightness or the overview artwork. */
enum class InterfacePalette(val key: String, val label: String, val sample: Int) {
    DEFAULT("default", "理工靛蓝", 0xff4355b9.toInt()),
    GRAPHITE("graphite", "石墨灰", 0xff626262.toInt()),
    FOREST("forest", "松林青", 0xff147d72.toInt()),
    SAND("sand", "暖砂金", 0xffa27636.toInt()),
    ROSE("rose", "暮霞玫", 0xffa65268.toInt());

    /** Only the original mode lets the overview seed also color the *rest* of the app. */
    internal fun globalCoverSeed(seed: Int?): Int? = seed.takeIf { this == DEFAULT }

    companion object {
        fun resolve(key: String?): InterfacePalette = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
