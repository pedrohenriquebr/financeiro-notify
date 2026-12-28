package com.example.domain

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** Como ler o padrão de uma regra; [codigo] é o valor do contrato e do banco. */
enum class TipoPadraoRegra(val codigo: String) {
  WILDCARD("wildcard"),
  REGEX("regex");

  companion object {
    fun deCodigo(codigo: String?): TipoPadraoRegra? = entries.firstOrNull { it.codigo == codigo }
  }
}

/**
 * Padrão de uma regra, com a semântica de CategorizationRule no desktop: busca parcial, sempre sem
 * diferenciar caixa e sem remover acentos.
 *
 * - wildcard: '*' só vale nas extremidades; no meio é literal, como todo o resto. Como a busca já é
 *   parcial, o '*' da extremidade não muda o resultado e é só descartado.
 * - regex: padrão cru, sem o prefixo "(?i)" do desktop.
 *
 * O motor de regex não é o do .NET (no aparelho é o ICU). Construções que só existem lá são
 * recusadas ao importar.
 */
class PadraoRegra private constructor(
  /** null = casa com qualquer texto (padrão só de '*'). */
  private val expressao: Pattern?,
  private val tipo: TipoPadraoRegra,
) {

  /** [limiteMs] vale só para regex; estourar o tempo ou falhar conta como não casar. */
  fun casa(texto: String, limiteMs: Long = LIMITE_REGEX_MS): Boolean = when {
    expressao == null -> true
    tipo == TipoPadraoRegra.WILDCARD -> expressao.matcher(texto).find()
    else -> BuscaRegex.encontra(expressao, texto, limiteMs)
  }

  companion object {
    /** Folga sobre os 100 ms do desktop, para uma pausa do aparelho não virar "não casou". */
    const val LIMITE_REGEX_MS = 500L

    // UNICODE_CASE: sem ele, "Á" e "á" seriam diferentes na JVM.
    private const val OPCOES = Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE

    /** null se o padrão estiver vazio ou for uma regex inválida. */
    fun compilar(tipo: TipoPadraoRegra, padrao: String): PadraoRegra? {
      if (padrao.isBlank()) return null
      val expressao = when (tipo) {
        TipoPadraoRegra.WILDCARD -> {
          val literal = padrao.removePrefix("*").removeSuffix("*")
          if (literal.isEmpty()) null else Pattern.compile(Pattern.quote(literal), OPCOES)
        }
        TipoPadraoRegra.REGEX -> try {
          Pattern.compile(padrao, OPCOES)
        } catch (e: IllegalArgumentException) {
          return null
        }
      }
      return PadraoRegra(expressao, tipo)
    }
  }
}

/**
 * Busca de regex com limite de tempo. O Java não tem esse limite, então a busca roda numa thread
 * própria e é abandonada se demorar.
 *
 * Na JVM a interrupção encerra a busca abandonada. No Android o ICU copia o texto e pode continuar
 * até o fim; por isso o mesmo padrão não roda de novo enquanto a busca anterior não terminar.
 */
private object BuscaRegex {

  private val abandonadas = ConcurrentHashMap<String, Busca>()

  fun encontra(expressao: Pattern, texto: String, limiteMs: Long): Boolean {
    val chave = expressao.pattern()
    abandonadas[chave]?.let { anterior ->
      if (!anterior.terminou) return false
      abandonadas.remove(chave, anterior)
    }

    val busca = Busca(expressao, texto)
    val thread = Thread(busca, "regra-regex").apply { isDaemon = true }
    thread.start()
    if (busca.fim.await(limiteMs, TimeUnit.MILLISECONDS)) return busca.encontrou
    abandonadas[chave] = busca
    thread.interrupt()
    return false
  }

  private class Busca(private val expressao: Pattern, private val texto: String) : Runnable {
    val fim = CountDownLatch(1)

    @Volatile
    var encontrou = false
      private set

    val terminou: Boolean get() = fim.count == 0L

    override fun run() {
      try {
        encontrou = expressao.matcher(TextoInterrompivel(texto)).find()
      } catch (e: RuntimeException) {
        // Interrompida ou recusada pelo motor de regex: não casa.
      } catch (e: StackOverflowError) {
        // Padrão recursivo demais para o texto: não casa.
      } finally {
        fim.countDown()
      }
    }
  }

  private class TextoInterrompivel(private val texto: CharSequence) : CharSequence {
    override val length: Int get() = texto.length

    override fun get(index: Int): Char {
      check(!Thread.currentThread().isInterrupted) { "Busca interrompida" }
      return texto[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
      TextoInterrompivel(texto.subSequence(startIndex, endIndex))

    override fun toString(): String = texto.toString()
  }
}
