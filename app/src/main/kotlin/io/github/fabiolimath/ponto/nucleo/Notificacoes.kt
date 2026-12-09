package io.github.fabiolimath.ponto.nucleo

import java.time.DayOfWeek
import java.time.LocalDate

/** O botão de uma notificação: abre o app e executa [acao] (com a [data] do PIT, se houver). */
data class BotaoDeAviso(val rotulo: String, val acao: Acao, val data: String? = null)

/**
 * Uma notificação do resultado de uma execução de [acao] (o ícone é o do atalho dela, num círculo
 * verde, ou vermelho se [falhou]).
 */
data class Aviso(
    val acao: Acao,
    val titulo: String,
    val texto: String,
    val ident: Int,
    val botao: BotaoDeAviso?,
    val falhou: Boolean = false,
)

/** As regras das notificações de resultado, sem Android. */
object Notificacoes {
    const val CANAL = "resultados"
    const val NOME_DO_CANAL = "Resultado das execuções"

    /** O ident do lembrete de fechar o ponto (o `LembreteReceiver`). */
    const val IDENT_LEMBRETE = 4

    /**
     * Uma notificação de sucesso por ação (1 a 3; o 4 é o do lembrete): a nova substitui a anterior.
     */
    fun ident(acao: Acao) = acao.ordinal + 1

    /**
     * Cada falha tem o seu ident (a partir de 1000, pelo relógio em segundos): uma falha nova, por
     * exemplo ao tentar de novo, não substitui a anterior, e um sucesso também não a apaga.
     */
    fun identDeFalha(agoraMs: Long) = 1000 + (agoraMs / 1000 % 1_000_000_000L).toInt()

    fun diaUtil(dia: LocalDate) = dia.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /**
     * As notificações de sucesso a apagar antes de executar [acao]: a da própria ação e a que tem o
     * botão dela: no fechamento, a da abertura ("Fechar ponto"); no PIT, a do fechamento ("Registrar
     * PIT"). A de falha fica, para não sumir o registro do erro.
     */
    fun apagarAntes(acao: Acao): List<Int> = listOf(ident(acao)) + when (acao) {
        Acao.ABRIR_PONTO -> emptyList()
        Acao.FECHAR_PONTO -> listOf(ident(Acao.ABRIR_PONTO))
        Acao.REGISTRAR_PIT -> listOf(ident(Acao.FECHAR_PONTO))
    }

    /**
     * A notificação do resultado de [acao], ou null se as notificações estão desligadas.
     * [titulo] é o status ("Abrir ponto: concluído."), [codigo] o código de saída (0 = sucesso) e
     * [dia] a data do PIT, se foi de outro dia.
     *
     * Na falha: botão "Tentar de novo" (com a mesma data do PIT). Ao abrir o ponto com sucesso: botão
     * "Fechar ponto", como no lembrete. Ao fechar o ponto com sucesso num dia útil: botão "Registrar
     * PIT" do dia, a menos que o PIT automático esteja ligado.
     */
    fun aviso(
        acao: Acao,
        titulo: String,
        saida: String,
        codigo: Int,
        dia: LocalDate?,
        preferencias: Preferencias,
        hoje: LocalDate = LocalDate.now(),
        agoraMs: Long = System.currentTimeMillis(),
    ): Aviso? {
        if (!preferencias.notificacoes) return null
        val botao = when {
            codigo != 0 -> BotaoDeAviso(
                "Tentar de novo", acao,
                if (acao == Acao.REGISTRAR_PIT && dia != null) Mascara.escreverData(dia) else null,
            )
            acao == Acao.ABRIR_PONTO -> BotaoDeAviso(Acao.FECHAR_PONTO.rotulo, Acao.FECHAR_PONTO)
            acao == Acao.FECHAR_PONTO && diaUtil(hoje) && !preferencias.pitAutomatico ->
                BotaoDeAviso(Acao.REGISTRAR_PIT.rotulo, Acao.REGISTRAR_PIT)
            else -> null
        }
        val texto = Executor.mensagemFinal(saida).ifEmpty { titulo }
        return Aviso(acao, titulo, texto, if (codigo != 0) identDeFalha(agoraMs) else ident(acao), botao, codigo != 0)
    }
}
