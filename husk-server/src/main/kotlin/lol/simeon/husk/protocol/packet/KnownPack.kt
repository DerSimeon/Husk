package lol.simeon.husk.protocol.packet

/** A data pack both sides may already have, e.g. `minecraft:core` at version "26.3". */
data class KnownPack(val namespace: String, val id: String, val version: String)
