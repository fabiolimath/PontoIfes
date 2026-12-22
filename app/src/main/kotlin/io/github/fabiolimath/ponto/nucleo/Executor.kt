package io.github.fabiolimath.ponto.nucleo

import io.github.fabiolimath.ponto.sigrh.Cancelamento
import io.github.fabiolimath.ponto.sigrh.ESPERAS_INSISTENTES
import io.github.fabiolimath.ponto.sigrh.PRAZO_INSISTENTE
import io.github.fabiolimath.ponto.sigrh.Resultado
import io.github.fabiolimath.ponto.sigrh.SaidaRefeicao
import io.github.fabiolimath.ponto.sigrh.Sigrh
import io.github.fabiolimath.ponto.sigrh.TIMEOUT
import io.github.fabiolimath.ponto.sigrh.TIMEOUT_AUTOMATICO
import io.github.fabiolimath.ponto.sigrh.codigo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Roda uma ação no SIGRH e grava a execução no log (o que o `executor.py` fazia com os scripts).
 * Uma ação por vez: quem chama garante.
 */
class Executor(
    private val registro: Registro,
    private val agora: () -> LocalDateTime = LocalDateTime::now,
    private val criar: (String, String, (String) -> Unit, Cancelamento, Boolean, Acao) -> Sigrh =
        { usuario, senha, saida, cancelamento, automatico, acao ->
            if (insistente(acao, automatico)) {
                Sigrh(usuario, senha, saida, cancelamento, TIMEOUT_AUTOMATICO, esperas = ESPERAS_INSISTENTES,
                    prazo = PRAZO_INSISTENTE, repetirForaDaRede = true)
            } else {
                Sigrh(usuario, senha, saida, cancelamento, if (automatico) TIMEOUT_AUTOMATICO else TIMEOUT)
            }
        },
) {
    /**
     * Executa [acao]; [aoEscrever] recebe cada trecho da saída (linhas com "\n"), de qualquer thread.
     * [dia] e [observacao] valem só para o PIT (sem [dia], hoje).
     * O "⏹️ Cancelado." já vem na saída do cliente: não é impresso de novo aqui.
     * [automatico]: as ações automáticas (timeout menor, marca "(automático)" no log); no
     * fechamento e no PIT, também uma tentativa por minuto por até 10 min ([insistente]).
     * [refeicao] e [limiteRefeicao]: a resposta de "Saída Refeição" no fechamento (Configurações).
     */
    suspend fun executar(
        acao: Acao,
        usuario: String,
        senha: String,
        dia: LocalDate? = null,
        observacao: String = "",
        aoEscrever: (String) -> Unit = {},
        cancelamento: Cancelamento = Cancelamento(),
        automatico: Boolean = false,
        refeicao: SaidaRefeicao = SaidaRefeicao.PELO_HORARIO,
        limiteRefeicao: LocalTime = LocalTime.of(14, 0),
    ): Resultado {
        val inicio = agora()
        val saida = StringBuilder()
        val sigrh = criar(usuario, senha, { linha ->
            val texto = linha + "\n"
            synchronized(saida) { saida.append(texto) }
            aoEscrever(texto)
        }, cancelamento, automatico, acao)
        val resultado = when (acao) {
            Acao.ABRIR_PONTO -> sigrh.abrirPonto()
            Acao.FECHAR_PONTO -> sigrh.fecharPonto(refeicao, limiteRefeicao)
            Acao.REGISTRAR_PIT ->
                if (dia != null) sigrh.registrarPit(dia, observacao) else sigrh.registrarPit(observacao = observacao)
        }
        // O log leva a data do PIT, mas não a observação (a saída já a mostra).
        val nome = when {
            acao == Acao.REGISTRAR_PIT && dia != null -> "${acao.chave} ${Mascara.escreverData(dia)}"
            automatico -> "${acao.chave} (automático)"
            else -> acao.chave
        }
        registro.gravar(nome, inicio, synchronized(saida) { saida.toString() }, resultado.codigo)
        return resultado
    }

    companion object {
        /**
         * O fechamento e o PIT automáticos insistem: no horário da saída a pessoa pode estar andando
         * pelo campus, com a rede indo e voltando, e ninguém está olhando para tentar de novo.
         * Os botões e a abertura pela Wi-Fi não (a abertura volta a tentar a cada conexão).
         * O "fora da rede" repetido só vale para o fechamento: o PIT não depende da rede do campus.
         */
        fun insistente(acao: Acao, automatico: Boolean) =
            automatico && (acao == Acao.FECHAR_PONTO || acao == Acao.REGISTRAR_PIT)

        /** Última linha não vazia da saída: o resultado que o cliente anuncia. */
        fun mensagemFinal(saida: String): String = saida.lines().lastOrNull { it.isNotBlank() }?.trim() ?: ""
    }
}
