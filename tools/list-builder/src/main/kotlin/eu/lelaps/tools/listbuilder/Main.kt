package eu.lelaps.tools.listbuilder

import eu.lelaps.core.rules.EnvelopeSigner
import eu.lelaps.core.rules.PackCodec
import java.io.File
import java.util.Base64
import kotlin.system.exitProcess

/**
 * Lelaps build tool. Runs on the developer PC or in GitHub Actions. Never ships in the app.
 *
 * Commands:
 *   keygen <privateKeyFile>                        Create an Ed25519 key. Prints the public key.
 *   sign-pack <region|global> <in.json> <out.pack>  Check and sign a pack.
 *   build-lists <config.json> <outDir>              Download, clean and sign blocklists (Phase 2).
 *
 * Key: env LELAPS_SIGNING_KEY_FILE (file with base64 private key) and LELAPS_SIGNING_KEY_ID.
 */
fun main(args: Array<String>) {
    val code =
        when (args.firstOrNull()) {
            "keygen" -> keygen(args.drop(1))
            "sign-pack" -> signPack(args.drop(1))
            "build-lists" -> BuildListsCommand.run(args.drop(1))
            else -> usage()
        }
    exitProcess(code)
}

private fun usage(): Int {
    System.err.println(
        "usage: keygen <file> | sign-pack <region|global> <in.json> <out.pack> | build-lists <config> <outDir>",
    )
    return 2
}

private fun keygen(args: List<String>): Int {
    val file = File(args.firstOrNull() ?: return usage())
    if (file.exists()) {
        System.err.println("refusing to overwrite ${file.path}")
        return 1
    }
    val (priv, pub) = EnvelopeSigner.generateKeyPair()
    file.parentFile?.mkdirs()
    file.writeText(Base64.getEncoder().encodeToString(priv))
    println("public key (base64): " + Base64.getEncoder().encodeToString(pub))
    return 0
}

internal fun loadSigner(): EnvelopeSigner {
    val path =
        System.getProperty("lelaps.signing.key.file")
            ?: System.getenv("LELAPS_SIGNING_KEY_FILE")
            ?: error("LELAPS_SIGNING_KEY_FILE not set")
    val keyId = System.getProperty("lelaps.signing.key.id") ?: System.getenv("LELAPS_SIGNING_KEY_ID") ?: "dev1"
    val priv = Base64.getDecoder().decode(File(path).readText().trim())
    return EnvelopeSigner(keyId, priv)
}

private fun signPack(args: List<String>): Int {
    if (args.size != 3) return usage()
    val (type, input, output) = args
    val json = File(input).readBytes()
    // Decode first: a pack that does not parse must never be signed.
    val normalized =
        when (type) {
            "region" -> PackCodec.encodeRegion(PackCodec.decodeRegion(json))
            "global" -> PackCodec.encodeGlobal(PackCodec.decodeGlobal(json))
            else -> return usage()
        }
    PackValidator.validate(type, normalized).let { problems ->
        if (problems.isNotEmpty()) {
            problems.forEach { System.err.println("invalid: $it") }
            return 1
        }
    }
    val out = File(output)
    out.parentFile?.mkdirs()
    out.writeBytes(loadSigner().sign(normalized))
    println("signed $input -> $output (${out.length()} bytes)")
    return 0
}
