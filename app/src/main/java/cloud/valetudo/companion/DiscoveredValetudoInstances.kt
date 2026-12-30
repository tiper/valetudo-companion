package cloud.valetudo.companion

data class DiscoveredValetudoInstance (
    val id: String,
    val model: String,
    val manufacturer: String,
    val valetudoVersion: String,
    val host: String,
    val serviceName: String,
    val name: String,
    /** Set for robots added by address; null for robots found via mDNS. */
    val savedUrl: String? = null,
    val status: RobotStatus? = null
) {
    val displayName: String
        get() = name.ifEmpty { "$manufacturer $model".trim() }.ifEmpty { host }

    val url: String
        get() = savedUrl ?: "http://${urlHost(host)}"

    override fun toString(): String = "$manufacturer $model ($host)"
}

data class DiscoveredUnprovisionedValetudoInstance (
    val model: String,
    val manufacturer: String,
    val valetudoVersion: String,
    val host: String,
) {
    override fun toString(): String = "$manufacturer $model ($host)"
}
