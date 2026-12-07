package lol.simeon.husk.root

import lol.simeon.husk.api.Root
import lol.simeon.husk.api.RootDescriptor
import java.net.URLClassLoader

/** A root instantiated from a jar, with its descriptor and owning classloader. */
data class LoadedRoot(
    val root: Root,
    val descriptor: RootDescriptor,
    val classLoader: URLClassLoader,
)
