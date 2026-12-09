package com.aion.vault.security.encryption

import com.aion.vault.core.util.Base64Codec
import com.aion.vault.domain.model.KdfParameters
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.SecureRandom

/**
 * Deriva chaves com Argon2id usando a implementação mantida pelo BouncyCastle.
 *
 * Não existe algoritmo próprio aqui. Os parâmetros ficam versionados no envelope, então um
 * cofre antigo continua legível mesmo depois que os parâmetros padrão mudarem.
 */
object Argon2KeyDeriver {

    /** Memória padrão: 64 MiB. Equilíbrio entre resistência e tempo em Android. */
    const val DEFAULT_MEMORY_KIB = 65_536

    /** Iterações padrão. */
    const val DEFAULT_ITERATIONS = 3

    /** Paralelismo padrão. */
    const val DEFAULT_PARALLELISM = 2

    /** Tamanho da chave derivada em bytes (AES-256). */
    const val DEFAULT_HASH_LENGTH_BYTES = AesGcmCipher.KEY_LENGTH_BYTES

    /** Tamanho do salt em bytes. */
    private const val SALT_LENGTH_BYTES = 16

    /** Gerador de salt. */
    private val secureRandom = SecureRandom()

    /** Cria parâmetros para um cofre novo, com salt aleatório de 16 bytes. */
    fun newParameters(): KdfParameters = KdfParameters(
        memoryKiB = DEFAULT_MEMORY_KIB,
        iterations = DEFAULT_ITERATIONS,
        parallelism = DEFAULT_PARALLELISM,
        hashLengthBytes = DEFAULT_HASH_LENGTH_BYTES,
        saltBase64 = Base64Codec.encode(ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) })
    )

    /**
     * Deriva [hashLengthBytes] bytes a partir de [secret] usando os [parameters] gravados no envelope.
     *
     * @param secret senha mestra ou chave de recuperação em bytes.
     */
    fun derive(secret: ByteArray, parameters: KdfParameters): ByteArray {
        val builder = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withSalt(Base64Codec.decode(parameters.saltBase64))
            .withIterations(parameters.iterations)
            .withMemoryAsKB(parameters.memoryKiB)
            .withParallelism(parameters.parallelism)

        val generator = Argon2BytesGenerator()
        generator.init(builder.build())
        return ByteArray(parameters.hashLengthBytes).also { output ->
            generator.generateBytes(secret, output)
        }
    }
}
