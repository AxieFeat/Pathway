package pathway.websocket

import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

internal class TlsFixture(val serverContext: SSLContext, val trust: KeyStore) {

    companion object {

        private const val ALIAS = "loopback"
        private const val STANDARD_STORE = "PKCS12"
        private const val PASSWORD_ENV = "PATHWAY_FIXTURE_PASSWORD"
        private const val KEYTOOL_FAILED = "Local TLS fixture generation failed."
        private const val HOST_NAME = "localhost"

        fun create(): TlsFixture {
            val directory = Files.createTempDirectory("pathway-local-cert")
            val file = directory.resolve("identity.p12")
            val password = UUID.randomUUID().toString().toCharArray()

            try {
                generate(file, password)
                val identity = KeyStore.getInstance(STANDARD_STORE)
                Files.newInputStream(file).use { input -> identity.load(input, password) }
                val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                managers.init(identity, password)
                val context = SSLContext.getInstance("TLS")
                context.init(managers.keyManagers, null, null)

                val trust = KeyStore.getInstance(STANDARD_STORE)
                trust.load(null, null)
                trust.setCertificateEntry(ALIAS, identity.getCertificate(ALIAS))

                return TlsFixture(context, trust)
            } finally {
                password.fill(Char.MIN_VALUE)
                Files.deleteIfExists(file)
                Files.deleteIfExists(directory)
            }
        }

        private fun generate(file: Path, password: CharArray) {
            val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
            val tool = Path.of(System.getProperty("java.home"), "bin", "keytool$suffix")
            val command = ProcessBuilder(
                tool.toString(), "-genkeypair", "-alias", ALIAS, "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", "CN=$HOST_NAME", "-ext", "SAN=DNS:$HOST_NAME", "-validity", "1",
                "-storetype", STANDARD_STORE, "-keystore", file.toString(), "-storepass:env", PASSWORD_ENV, "-noprompt",
            )
            command.environment()[PASSWORD_ENV] = String(password)
            val process = command.redirectErrorStream(true).start()
            try {
                check(process.waitFor(LoopbackFixtures.WAIT_SECONDS, TimeUnit.SECONDS) && process.exitValue() == 0) { KEYTOOL_FAILED }
            } finally {
                process.destroyForcibly()
            }
        }
    }
}
