package io.github.fabiolimath.ponto.sigrh

import org.jsoup.nodes.Element
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Clock
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

const val BASE = "https://sigrh.ifes.edu.br"
internal const val LOGIN = "/sigrh/login.jsf"
internal const val PONTO = "/sigrh/frequencia/ponto_eletronico/cadastro_ponto_eletronico.jsf"
internal const val PORTAL = "/sigrh/servidor/portal/servidor.jsf"
internal const val AUSENCIA = "/sigrh/dap/ausencia/form.jsf"

/**
 * Espera antes de cada nova tentativa, em segundos: cresce para aguentar a rede sumir por até
 * uns 2 minutos (troca de Wi-Fi ao chegar no campus, DNS ainda sem resposta).
 */
val ESPERAS: List<Long> = listOf(10, 20, 30, 60)

/**
 * O fechamento e o PIT automáticos insistem mais: uma tentativa por minuto durante [PRAZO_INSISTENTE],
 * porque no horário da saída a pessoa pode estar andando pelo campus, entre uma rede e outra.
 */
val ESPERAS_INSISTENTES: List<Long> = List(10) { 60L }

/** Nenhuma espera termina depois disto (segundos desde o início): as requisições lentas contam. */
const val PRAZO_INSISTENTE = 600L

internal const val DICA_WIFI = "Confira se está conectado à Wi-Fi do campus."

/** O PIT não depende da rede do campus: basta a internet. */
internal const val DICA_INTERNET = "Confira se está conectado à internet."

/**
 * Cliente do SIGRH: abre e fecha o ponto e registra o PIT, como os scripts Python
 * (`abrir_ponto.py`, `fechar_ponto.py`, `registrar_pit.py`).
 *
 * Cada linha que os scripts imprimiam vai para [saida], com os mesmos textos; a última é a
 * [Resultado.mensagem]. Uma ação por vez em cada instância.
 *
 * @param cancelamento o botão Cancelar (ver [Cancelamento]).
 * @param timeout por requisição, em segundos ([TIMEOUT_AUTOMATICO] nas ações automáticas).
 * @param esperas entre as tentativas, em segundos ([ESPERAS_INSISTENTES] no fechamento e no PIT automáticos).
 * @param prazo em segundos desde o início: não espera para tentar de novo se a espera passaria dele.
 * @param repetirForaDaRede no fechamento, "fora da rede do campus" antes do envio também é repetido
 *   (o celular pode ter caído nos dados móveis por um momento).
 * @param base, relogio, cronometro trocados só nos testes.
 */
class Sigrh(
    private val usuario: String,
    private val senha: String,
    private val saida: (String) -> Unit = {},
    private val cancelamento: Cancelamento = Cancelamento(),
    private val timeout: Long = TIMEOUT,
    private val base: String = BASE,
    private val esperas: List<Long> = ESPERAS,
    private val relogio: Clock = Clock.systemDefaultZone(),
    private val prazo: Long? = null,
    private val repetirForaDaRede: Boolean = false,
    private val cronometro: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val tentativas get() = esperas.size + 1

    /**
     * Registra a entrada. "Já estava aberto" também é sucesso.
     *
     * Um envio incerto (o SIGRH não respondeu a tempo) é repetido, como no PIT e ao contrário do
     * fechamento: a nova tentativa faz o login de novo, e com a entrada já registrada o SIGRH mostra o
     * ponto aberto, sem registrar duas vezes. Aí o resultado diz que a entrada foi registrada.
     */
    suspend fun abrirPonto(): Resultado =
        executar(
            falha = { "🔓❌ SIGRH: entrada não registrada: $it" },
            depoisDeIncerto = AbrirPonto::confirmada,
        ) { sessao ->
            AbrirPonto.abrir(sessao, usuario, senha, cancelamento)
        }

    /**
     * Registra a saída; [refeicao] e [limiteRefeicao] (o horário do modo pelo horário) respondem o
     * campo "Saída Refeição", quando a tela o pede.
     */
    suspend fun fecharPonto(
        refeicao: SaidaRefeicao = SaidaRefeicao.PELO_HORARIO,
        limiteRefeicao: java.time.LocalTime = FecharPonto.LIMITE_ALMOCO,
    ): Resultado =
        executar(falha = { "🔐❌ SIGRH: saída não registrada: $it" }, repetirForaDaRede = repetirForaDaRede) { sessao ->
            FecharPonto.fechar(sessao, usuario, senha, cancelamento, saida, relogio, refeicao, limiteRefeicao)
        }

    /**
     * Registra o PIT de [dia] (padrão: hoje) com a [observacao] (vazia vira a padrão).
     * Sábado e domingo: nada é feito, e o resultado é sucesso. 00:00 horas calculadas pelo SIGRH
     * (PIT já registrado, ou ponto do dia com 8 horas ou mais) também é sucesso, sem enviar.
     *
     * Como na abertura, um envio incerto é repetido: a nova tentativa vê 00:00 horas se o PIT
     * ficou registrado, sem registrar duas vezes.
     */
    suspend fun registrarPit(
        dia: LocalDate = LocalDate.now(relogio),
        observacao: String = RegistrarPit.OBSERVACAO_PADRAO,
    ): Resultado {
        val data = RegistrarPit.formatar(dia)
        val semana = RegistrarPit.diaDaSemana(dia)
        if (dia.dayOfWeek.value >= 6) {
            return fim(Resultado.Sucesso(
                "$data é $semana: o PIT só é registrado de segunda a sexta. Nada feito."))
        }
        if (usuario.isEmpty() || senha.isEmpty()) return semCredenciais()
        val obs = observacao.trim().ifEmpty { RegistrarPit.OBSERVACAO_PADRAO }
        saida("Registrando o PIT de $data ($semana), observação: ${repr(obs)}")
        return executar(
            falha = { "📋❌ SIGRH: PIT de $data não registrado: $it" },
            conferirCredenciais = false,
            dica = DICA_INTERNET,
            depoisDeIncerto = RegistrarPit::confirmado,
        ) {
            RegistrarPit.registrar(it, data, obs, usuario, senha, cancelamento, saida)
        }
    }

    /**
     * O laço de tentativas dos scripts: [acao] devolve a mensagem de sucesso. Recusas e envios
     * incertos param na hora; os outros erros (rede, página inesperada) são repetidos depois
     * das [esperas], até o [prazo]. Com [repetirForaDaRede], a recusa "fora da rede" também (só o
     * fechamento a usa, e lá ela vem antes do envio final).
     *
     * Com [depoisDeIncerto], o envio incerto também é repetido (a abertura e o PIT, que conferem na
     * nova tentativa se ficou registrado): um sucesso depois dele tem a mensagem trocada por
     * [depoisDeIncerto], e uma falha continua sendo envio incerto.
     */
    private suspend fun executar(
        falha: (String) -> String,
        conferirCredenciais: Boolean = true,
        dica: String = DICA_WIFI,
        repetirForaDaRede: Boolean = false,
        depoisDeIncerto: ((String) -> String)? = null,
        acao: suspend (Sessao) -> String,
    ): Resultado {
        if (conferirCredenciais && (usuario.isEmpty() || senha.isEmpty())) return semCredenciais()
        val inicio = cronometro()
        var erro: Exception? = null
        var incerto: Incerto? = null
        try {
            for (tentativa in 1..tentativas) {
                cancelamento.conferir()
                try {
                    val mensagem = acao(Sessao(base, cancelamento, timeout))
                    return fim(Resultado.Sucesso(
                        if (incerto != null && depoisDeIncerto != null) depoisDeIncerto(mensagem) else mensagem))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Cancelado) {
                    throw e
                } catch (e: Recusa) {
                    if (!(repetirForaDaRede && e.foraDaRede)) {
                        erro = e
                        break
                    }
                    erro = e
                    saida("Tentativa $tentativa falhou: ${e.message}")
                    if (!esperarParaRepetir(tentativa, inicio)) break
                } catch (e: Incerto) {
                    erro = e
                    if (depoisDeIncerto == null) break
                    incerto = e
                    saida("Tentativa $tentativa: ${e.message}")
                    saida("Conferindo numa nova tentativa se ficou registrado...")
                    if (!esperarParaRepetir(tentativa, inicio)) break
                } catch (e: Exception) {
                    // Uma requisição interrompida pelo Cancelar chega aqui como erro de rede.
                    cancelamento.conferir()
                    erro = e
                    saida("Tentativa $tentativa falhou: ${resumir(e, dica)}")
                    detalhe(e)?.let { saida("Detalhe: $it") }
                    if (!esperarParaRepetir(tentativa, inicio)) break
                }
            }
        } catch (e: Cancelado) {
            return fim(Resultado.Cancelado)
        }
        // Depois de um envio incerto, uma falha seguinte (sem rede, por exemplo) não diz se registrou.
        val ultimo = incerto ?: erro!!
        val mensagem = falha(resumir(ultimo, dica))
        return fim(when (val e = ultimo) {
            is Recusa -> if (e.foraDaRede) Resultado.ForaDaRede(mensagem) else Resultado.Recusado(mensagem)
            is Incerto -> Resultado.EnvioIncerto(mensagem)
            is ForaDaRedeAinda -> Resultado.ForaDaRede(mensagem)
            is IOException -> Resultado.FalhaDeConexao(mensagem)
            is ErroHttp -> if (e.codigo >= 500) Resultado.FalhaDeConexao(mensagem) else Resultado.Recusado(mensagem)
            else -> Resultado.Recusado(mensagem)
        })
    }

    /** Espera antes da próxima tentativa; false se não há próxima (acabaram as esperas ou o prazo). */
    private suspend fun esperarParaRepetir(tentativa: Int, inicio: Long): Boolean {
        if (tentativa >= tentativas) return false
        val espera = esperas[tentativa - 1]
        if (prazo != null && (cronometro() - inicio) / 1000 + espera > prazo) {
            saida("Sem nova tentativa: passaria de ${prazo / 60} min.")
            return false
        }
        saida("Tentando de novo em ${espera}s...")
        cancelamento.esperar(espera)
        return true
    }

    private fun semCredenciais() = fim(Resultado.Recusado("Usuário e senha do SIGRH não definidos."))

    private fun fim(resultado: Resultado): Resultado {
        saida(resultado.mensagem)
        return resultado
    }
}

/** Texto curto do erro: sem rede, não mostra a exceção inteira. */
internal fun resumir(e: Throwable, dica: String = DICA_WIFI): String = when (e) {
    is InterruptedIOException -> "o SIGRH não respondeu a tempo" // inclui SocketTimeoutException
    is IOException -> "sem conexão. $dica"
    else -> e.message ?: e.toString()
}

/**
 * O erro de rede por extenso, para o log: "sem conexão" junta casos bem diferentes (sem Wi-Fi,
 * DNS, certificado recusado...). Null quando o [resumir] já diz tudo.
 */
internal fun detalhe(e: Throwable): String? {
    if (e !is IOException || e is InterruptedIOException) return null
    val causas = generateSequence<Throwable>(e) { it.cause }.take(4)
        .map { "${it.javaClass.simpleName}: ${it.message ?: ""}".trim().removeSuffix(":") }
    return causas.distinct().joinToString(" <- ").take(300)
}

/** Como o `repr` do Python para um texto: entre aspas simples, ou duplas se tiver aspas simples. */
internal fun repr(texto: String): String =
    if ('\'' in texto && '"' !in texto) "\"$texto\"" else "'${texto.replace("'", "\\'")}'"

/** Junta os espaços, como o `re.sub(r"\s+", " ", ...).strip()` dos scripts. */
internal fun compactar(texto: String) = texto.replace(Regex("\\s+"), " ").trim()

// -----------------------------------
// ERROS QUE DECIDEM O LAÇO
// -----------------------------------

/** O SIGRH recusou o pedido (senha errada, fora da rede...): não adianta repetir. */
internal class Recusa(mensagem: String, val foraDaRede: Boolean = false) : Exception(mensagem)

/** Falhou depois do envio final: repetir poderia registrar duas vezes. */
internal class Incerto(mensagem: String) : Exception(mensagem)

/** O IP não é do campus antes do envio: repete-se, porque a Wi-Fi pode estar conectando. */
internal class ForaDaRedeAinda(mensagem: String) : Exception(mensagem)

// -----------------------------------
// LEITURA DAS PÁGINAS (comum aos três)
// -----------------------------------

/** O `javax.faces.ViewState` de [form] (ou da página, se o form faltar ou não for dado). */
internal fun viewstate(pagina: Pagina, form: String? = null): String {
    val raiz: Element = form?.let { pagina.form(it) } ?: pagina.doc
    return input(raiz, "javax.faces.ViewState")?.attr("value")
        ?: throw Exception("ViewState não encontrado na página")
}

/** Textos das listas de aviso do SIGRH (`<ul class="info|erros|warning">`). */
internal fun mensagens(pagina: Pagina, classe: String): List<String> =
    pagina.doc.select("ul").filter { it.hasClass(classe) }
        .flatMap { ul -> ul.select("li").map { it.text().trim() } }

/**
 * Faz o login e devolve a página seguinte. [erros] escolhe as mensagens mostradas na recusa
 * (o abrir também mostra os avisos `warning`).
 */
internal suspend fun entrar(
    sessao: Sessao,
    usuario: String,
    senha: String,
    erros: (Pagina) -> List<String> = { mensagens(it, "erros") },
): Pagina {
    val login = sessao.get(LOGIN)
    val pagina = sessao.post(LOGIN, formulario(linkedMapOf(
        "formLogin" to "formLogin",
        "width" to "1920",
        "height" to "1080",
        "urlRedirect" to "",
        "acessibilidade" to "",
        "login" to usuario,
        "senha" to senha,
        "logar" to "Entrar",
        "javax.faces.ViewState" to viewstate(login),
    ))).pagina
    if (pagina.form("formLogin") != null) {
        val motivos = erros(pagina).ifEmpty { listOf("usuário ou senha inválidos") }
        throw Recusa("Login recusado: " + motivos.joinToString("; "))
    }
    return pagina
}

/**
 * O envio final; um erro de rede ou HTTP aqui vira [Incerto] ("[oQue] (motivo); confira no
 * SIGRH"), porque o registro pode ter ficado feito.
 */
internal suspend fun enviarFinal(
    oQue: String,
    dica: String = DICA_WIFI,
    envio: suspend () -> Resposta,
): Resposta =
    try {
        envio().conferir()
    } catch (e: IOException) {
        throw Incerto("$oQue (${resumir(e, dica)}); confira no SIGRH")
    } catch (e: ErroHttp) {
        throw Incerto("$oQue (${resumir(e, dica)}); confira no SIGRH")
    }
