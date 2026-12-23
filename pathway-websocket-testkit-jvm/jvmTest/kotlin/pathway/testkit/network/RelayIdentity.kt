package pathway.testkit.network

import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

internal class RelayIdentity(val context: SSLContext, val trust: KeyStore) {

    companion object {

        private const val ALIAS = "loopback"
        private const val FORMAT = "PKCS12"
        private const val PASSWORD_ENV = "PATHWAY_LOCAL_TEST_PASSWORD"

        val shared: RelayIdentity by lazy { create() }

        private fun create(): RelayIdentity {
            val root = Files.createTempDirectory("pathway-relay-identity")
            val file = root.resolve("temporary.p12")
            val password = UUID.randomUUID().toString().toCharArray()
            try {
                generate(file, password)
                val keys = KeyStore.getInstance(FORMAT)
                Files.newInputStream(file).use { keys.load(it, password) }
                val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                managers.init(keys, password)
                val context = SSLContext.getInstance("TLS")
                context.init(managers.keyManagers, null, null)

                val trust = KeyStore.getInstance(FORMAT)
                trust.load(null, null)
                trust.setCertificateEntry(ALIAS, keys.getCertificate(ALIAS))

                return RelayIdentity(context, trust)
            } finally {
                password.fill(Char.MIN_VALUE)
                Files.deleteIfExists(file)
                Files.deleteIfExists(root)
            }
        }

        private fun generate(file: Path, password: CharArray) {
            val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
            val tool = Path.of(System.getProperty("java.home"), "bin", "keytool$suffix")
            val builder = ProcessBuilder(
                tool.toString(), "-genkeypair", "-alias", ALIAS, "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", "CN=localhost", "-ext", "SAN=DNS:localhost", "-validity", "1",
                "-storetype", FORMAT, "-keystore", file.toString(), "-storepass:env", PASSWORD_ENV, "-noprompt",
            )
            builder.environment()[PASSWORD_ENV] = String(password)
            val process = builder.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                val ended = process.waitFor(RelayTestSockets.WAIT_SECONDS, TimeUnit.SECONDS)
                check(ended && process.exitValue() == 0) { "Local identity creation failed." }
            } finally {
                process.destroyForcibly()
            }
        }
    }
}
