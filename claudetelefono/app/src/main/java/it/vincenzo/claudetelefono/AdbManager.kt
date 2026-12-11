package it.vincenzo.claudetelefono

import android.content.Context
import android.os.Build
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.PrivateKeyUsageExtension
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import io.github.muntashirakon.adb.android.AndroidUtils
import java.io.File
import java.io.InputStreamReader
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// ADB integrato (libadb-android): l'app parla con l'adbd del suo stesso telefono, con permessi "shell" (non root).
// Chiave e certificato stanno solo nella cartella privata dell'app (allowBackup=false).
class AdbManager private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private val chiave: PrivateKey
    private val certificato: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        val fk = File(ctx.filesDir, "private.key")
        val fc = File(ctx.filesDir, "cert.der")
        if (fk.exists() && fc.exists()) {
            chiave = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(fk.readBytes()))
            certificato = fc.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        } else {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048, SecureRandom.getInstance("SHA1PRNG"))
            val coppia = kpg.generateKeyPair()
            val nome = X500Name("CN=ClaudeTelefono")
            val da = Date()
            val a = Date(System.currentTimeMillis() + 10L * 365 * 24 * 3600 * 1000)
            val estensioni = CertificateExtensions()
            estensioni.set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(coppia.public).identifier))
            estensioni.set("PrivateKeyUsage", PrivateKeyUsageExtension(da, a))
            val info = X509CertInfo()
            info.set("version", CertificateVersion(2))
            info.set("serialNumber", CertificateSerialNumber(Random().nextInt() and Int.MAX_VALUE))
            info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get("SHA512withRSA")))
            info.set("subject", CertificateSubjectName(nome))
            info.set("key", CertificateX509Key(coppia.public))
            info.set("validity", CertificateValidity(da, a))
            info.set("issuer", CertificateIssuerName(nome))
            info.set("extensions", estensioni)
            val cert = X509CertImpl(info)
            cert.sign(coppia.private, "SHA512withRSA")
            chiave = coppia.private
            certificato = cert
            fk.writeBytes(chiave.encoded)
            fc.writeBytes(certificato.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = chiave
    override fun getCertificate(): Certificate = certificato
    override fun getDeviceName(): String = "ClaudeTelefono"

    // ADB su TCP (porta 5555, locale): funziona anche senza Wi-Fi, finche' il telefono non si riavvia.
    fun collegaLocale(): Boolean = try { isConnected || connect(Config.PORTA_TCP) } catch (_: Throwable) { false }

    // Debug Wi-Fi: 1 collegato, 0 non raggiungibile (serve un Wi-Fi), -1 serve il pairing.
    fun collegaWifi(ctx: Context): Int = try {
        if (autoConnect(ctx, 8000)) 1 else 0
    } catch (_: AdbPairingRequiredException) {
        -1
    } catch (_: Throwable) {
        0
    }

    // Cerca la porta del pairing (compare solo mentre e' aperto "Associa dispositivo con codice"). -1 se non la trova.
    fun trovaPortaPairing(ctx: Context, secondi: Long): Int {
        val trovata = AtomicInteger(-1)
        val fatto = CountDownLatch(1)
        val mdns = AdbMdns(ctx, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { _, porta ->
            trovata.set(porta)
            fatto.countDown()
        }
        mdns.start()
        try { fatto.await(secondi, TimeUnit.SECONDS) } finally { mdns.stop() }
        return trovata.get()
    }

    fun accoppia(ctx: Context, porta: Int, codice: String): Boolean =
        pair(AndroidUtils.getHostIpAddress(ctx), porta, codice)

    // Riavvia adbd in modalita' TCP e si ricollega su 127.0.0.1:5555.
    fun passaATcp(): Boolean {
        try {
            val s = openStream("tcpip:${Config.PORTA_TCP}")
            try { s.close() } catch (_: Throwable) {}
        } catch (_: Throwable) {
        }
        Thread.sleep(3000)
        try { disconnect() } catch (_: Throwable) {}
        repeat(6) {
            if (collegaLocale()) return true
            Thread.sleep(1500)
        }
        return false
    }

    // Esegue uno script con la shell ADB. Restituisce (codice di uscita, uscita senza \r). 124 = tempo scaduto.
    fun esegui(comando: String, maxSecondi: Long): Pair<Int, String> {
        val s = openStream("shell:$comando\necho __USCITA=\$?")
        val out = StringBuilder()
        val lettore = Thread {
            try {
                InputStreamReader(s.openInputStream(), Charsets.UTF_8).use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        var fine = false
                        synchronized(out) {
                            if (out.length < 60000) out.append(buf, 0, n)
                            // il flusso non sempre si chiude: ci si ferma al marcatore di fine (altrimenti 120 s di attesa)
                            fine = FINE.containsMatchIn(out.takeLast(48))
                        }
                        if (fine) break
                    }
                }
            } catch (_: Throwable) {
            }
        }
        lettore.start()
        lettore.join(maxSecondi * 1000)
        val finito = !lettore.isAlive
        if (!finito) try { s.close() } catch (_: Throwable) {}
        var testo = synchronized(out) { out.toString() }.replace("\r", "")
        var uscita = if (finito) 0 else 124
        val m = Regex("__USCITA=(\\d+)\\s*$").find(testo)
        if (m != null) {
            uscita = m.groupValues[1].toInt()
            testo = testo.substring(0, m.range.first)
        }
        return Pair(uscita, testo)
    }

    // Copia un file sul telefono (cartella condivisa con la shell) attraverso il flusso ADB.
    fun caricaFile(file: File, destinazione: String) {
        val s = openStream("shell:cat > $destinazione")
        val o = s.openOutputStream()
        file.inputStream().use { it.copyTo(o, 16384) }
        o.flush()
        s.close()
    }

    companion object {
        private val FINE = Regex("__USCITA=\\d+\\r?\\n$")
        @Volatile private var istanza: AdbManager? = null
        fun get(ctx: Context): AdbManager = istanza ?: synchronized(this) {
            istanza ?: AdbManager(ctx.applicationContext).also { istanza = it }
        }
    }
}
