package io.github.fabiolimath.ponto.sigrh

import io.github.fabiolimath.ponto.sigrh.SigrhFalso.Companion.TENTATIVAS
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import java.time.LocalTime
import kotlin.test.assertTrue

/** Porte do `test_fechar_ponto.py`: fechar o ponto contra um SIGRH falso (páginas mínimas no formato do real). */
class FecharPontoTest {
    private companion object {
        const val LOGIN_PAGINA = """<form id="formLogin"><input name="javax.faces.ViewState" value="j_id1"/></form>"""
        const val LOGIN_ERRO = """<ul class="erros"><li>Usuário e/ou senha inválidos</li></ul>""" + LOGIN_PAGINA
        const val PORTAL_PAGINA = """<form id="menu:FormMenuServidor"><input name="javax.faces.ViewState" value="j_id2"/></form>
<form id="painelAcessoDadosServidor">
<a id="painelAcessoDadosServidor:linkPontoEletronicoAntigo" href="#">Ponto Eletrônico</a>
<input name="javax.faces.ViewState" value="j_id2"/></form>"""
        const val ABERTO = """<form id="idFormDadosEntradaSaida" accept-charset="ISO-8859-1">
<table><tbody><tr><th class="rotulo">Hora de Entrada:</th><td>17:52:55</td></tr></tbody></table>
<textarea name="idFormDadosEntradaSaida:observacoes"></textarea>
<input name="idFormDadosEntradaSaida:idBtnRegistrarSaida" type="submit" value="Registrar Saída"/>
<input name="javax.faces.ViewState" value="j_id3"/></form>"""
        const val FECHADO = """<form id="idFormDadosEntradaSaida">
<input name="idFormDadosEntradaSaida:idBtnRegistrarEntrada" type="submit" value="Registrar Entrada"/>
<input name="javax.faces.ViewState" value="j_id4"/></form>"""
        // Como o h:selectOneRadio do JSF desenha um par Sim/Não.
        // "Saída Refeição: (•) Sim ( ) Não" no print de 25/11, com Sim marcado.
        const val RADIO_ALMOCO = """<table id="idFormDadosEntradaSaida:saidaAlmoco"><tr>
<td><input type="radio" name="idFormDadosEntradaSaida:saidaAlmoco" id="idFormDadosEntradaSaida:saidaAlmoco:0" value="true" checked="checked"/><label for="idFormDadosEntradaSaida:saidaAlmoco:0"> Sim</label></td>
<td><input type="radio" name="idFormDadosEntradaSaida:saidaAlmoco" id="idFormDadosEntradaSaida:saidaAlmoco:1" value="false"/><label for="idFormDadosEntradaSaida:saidaAlmoco:1"> Não</label></td>
</tr></table>"""
        const val SUCESSO = """<ul class="info"><li>Operação realizada com sucesso!</li></ul>""" + FECHADO
        const val BLOQUEADO = """<ul class="erros"><li>O Endereço IP de seu computador não tem autorização para registrar
o Ponto Eletrônico. Em caso de dúvidas entrar em contato com a Administração do Sistema.</li></ul>""" + PORTAL_PAGINA
    }

    private val paginas = mutableMapOf<String, String>()
    private lateinit var falso: SigrhFalso

    @BeforeTest
    fun ligar() {
        paginas.putAll(mapOf("login" to LOGIN_PAGINA, "apos_login" to PORTAL_PAGINA, "ponto" to ABERTO,
            "saida" to SUCESSO))
        falso = SigrhFalso { p ->
            if (p.metodo == "GET") {
                when (p.caminho) {
                    LOGIN -> paginas.getValue("login")
                    PONTO -> paginas.getValue("ponto")
                    else -> PORTAL_PAGINA
                }
            } else {
                when (p.caminho) {
                    LOGIN -> paginas.getValue("apos_login")
                    PORTAL -> paginas.getValue("ponto")
                    else -> paginas.getValue("saida")
                }
            }
        }
    }

    @AfterTest
    fun desligar() = falso.close()

    private fun fechar(cancelamento: Cancelamento = Cancelamento(), saida: (String) -> Unit = {}) =
        runBlocking { falso.cliente(cancelamento = cancelamento, saida = saida).fecharPonto() }

    private fun envios() = falso.chamadas("POST", PONTO)
    private fun logins() = falso.pedidos.count { it.caminho == LOGIN }

    @Test
    fun `fecha pelo link do portal como na captura`() {
        val r = fechar()

        assertEquals(Resultado.Sucesso("✅🔐📌 SIGRH: saída registrada às 17:15"), r)
        val menu = falso.pedidos[2]
        assertEquals("POST" to PORTAL, menu.metodo to menu.caminho)
        assertEquals(mapOf(
            "painelAcessoDadosServidor" to "painelAcessoDadosServidor",
            "javax.faces.ViewState" to "j_id2",
            "painelAcessoDadosServidor:linkPontoEletronicoAntigo" to "painelAcessoDadosServidor:linkPontoEletronicoAntigo",
        ), menu.campos())
        val envio = falso.pedidos.last()
        assertEquals("POST" to PONTO, envio.metodo to envio.caminho)
        assertTrue("Registrar+Sa%EDda" in envio.corpo) // ISO-8859-1, como o navegador
        assertEquals(mapOf(
            "idFormDadosEntradaSaida" to "idFormDadosEntradaSaida",
            "idFormDadosEntradaSaida:observacoes" to "",
            "idFormDadosEntradaSaida:idBtnRegistrarSaida" to "Registrar Saída",
            "javax.faces.ViewState" to "j_id3",
        ), envio.campos(Charsets.ISO_8859_1))
        assertTrue("Hora de entrada: 17:52:55" in falso.saida)
        assertTrue("Operação realizada com sucesso!" in falso.saida)
        assertTrue("saída registrada" in falso.saida)
    }

    @Test
    fun `saida para almoco obrigatoria envia nao depois das 14h`() {
        paginas["ponto"] = ABERTO.replace("<textarea", RADIO_ALMOCO + "<textarea")

        assertIs<Resultado.Sucesso>(fechar())
        val campos = falso.pedidos.last().campos(Charsets.ISO_8859_1)
        assertEquals("false", campos["idFormDadosEntradaSaida:saidaAlmoco"])
        assertTrue("Saída refeição: Não" in falso.saida)
    }

    @Test
    fun `almoco escolhe sim antes das 14h e nao depois`() {
        val radio = Pagina.ler(ABERTO.replace("<textarea", RADIO_ALMOCO + "<textarea"))
        assertEquals("true", FecharPonto.almoco(radio, LocalTime.of(12, 0))!!.valor)
        assertEquals("false", FecharPonto.almoco(radio, LocalTime.of(15, 50))!!.valor)
        val select = Pagina.ler(ABERTO.replace("<textarea", """<select name="idFormDadosEntradaSaida:saidaAlmoco">
<option value="">Selecione</option><option value="S">Sim</option><option value="N">Não</option></select><textarea"""))
        assertEquals("S", FecharPonto.almoco(select, LocalTime.of(11, 59))!!.valor)
        assertEquals("N", FecharPonto.almoco(select, LocalTime.of(18, 0))!!.valor)
        assertNull(FecharPonto.almoco(Pagina.ler(ABERTO), LocalTime.of(12, 0)))
        assertEquals("false", FecharPonto.almoco(radio, LocalTime.of(12, 0), SaidaRefeicao.SEMPRE_NAO)!!.valor)
        assertEquals("true", FecharPonto.almoco(radio, LocalTime.of(17, 0), SaidaRefeicao.SEMPRE_SIM)!!.valor)
        val as13 = LocalTime.of(13, 0)
        assertEquals("true", FecharPonto.almoco(radio, LocalTime.of(12, 59), SaidaRefeicao.PELO_HORARIO, as13)!!.valor)
        assertEquals("false", FecharPonto.almoco(radio, LocalTime.of(13, 0), SaidaRefeicao.PELO_HORARIO, as13)!!.valor)
    }

    @Test
    fun `almoco com opcoes desconhecidas recusa sem enviar`() {
        paginas["ponto"] = ABERTO.replace("<textarea", """<select name="idFormDadosEntradaSaida:saidaAlmoco">
<option value="1">Intervalo</option></select><textarea""")

        val r = fechar()

        assertIs<Resultado.Recusado>(r)
        assertTrue("Intervalo (1)" in r.mensagem)
        assertTrue(envios().isEmpty())
    }

    @Test
    fun `usa a tela do ponto que aparece logo apos o login`() {
        paginas["apos_login"] = ABERTO

        assertIs<Resultado.Sucesso>(fechar())
        assertEquals(listOf(LOGIN, LOGIN, PONTO), falso.pedidos.map { it.caminho })
    }

    @Test
    fun `sem entrada aberta nao clica nem repete`() {
        paginas["ponto"] = FECHADO

        val r = fechar()

        assertIs<Resultado.Recusado>(r)
        assertTrue(envios().isEmpty())
        assertEquals(2, logins()) // uma tentativa só
        assertTrue("não há entrada aberta" in falso.saida)
    }

    @Test
    fun `login recusado nao repete`() {
        paginas["apos_login"] = LOGIN_ERRO

        assertIs<Resultado.Recusado>(fechar())
        assertEquals(2, falso.pedidos.size)
        assertTrue("Usuário e/ou senha inválidos" in falso.saida)
    }

    private fun foraDoCampus(pagina: String) {
        paginas["ponto"] = pagina

        val r = fechar()

        assertIs<Resultado.ForaDaRede>(r)
        assertEquals(2, logins()) // uma tentativa só
        assertTrue(envios().isEmpty())
        assertTrue("não tem autorização para registrar" in falso.saida)
        assertTrue("fora da rede do campus" in falso.saida)
    }

    @Test
    fun `fora do campus avisa e nao repete`() = foraDoCampus(BLOQUEADO)

    @Test
    fun `fora do campus sem a lista de erros avisa e nao repete`() =
        foraDoCampus(BLOQUEADO.replace("class=\"erros\"", "class=\"x\""))

    @Test
    fun `erro do SIGRH na saida e mostrado`() {
        paginas["saida"] = """<ul class="erros"><li>Horário fora do permitido.</li></ul>""" + ABERTO

        assertIs<Resultado.Recusado>(fechar())
        assertTrue("Horário fora do permitido." in falso.saida)
    }

    @Test
    fun `sem confirmacao nao repete`() {
        paginas["saida"] = ABERTO

        assertIs<Resultado.EnvioIncerto>(fechar())
        assertEquals(1, falso.pedidos.count { it.caminho == PONTO })
        assertTrue("confira no SIGRH" in falso.saida)
    }

    @Test
    fun `queda de rede ao enviar nao repete`() {
        paginas["saida"] = QUEDA

        assertIs<Resultado.EnvioIncerto>(fechar())
        assertEquals(1, falso.pedidos.count { it.caminho == PONTO })
        assertTrue("confira no SIGRH" in falso.saida)
    }

    @Test
    fun `falha antes de enviar repete`() {
        paginas["login"] = "<html>manutenção</html>"

        assertEquals(1, fechar().codigo)
        assertEquals(TENTATIVAS, falso.linhas.count { "falhou" in it })
    }

    // ---------------- fechamento automático: insistente ----------------

    /** Cliente como o do fechamento automático, sem esperas de verdade; cada leitura do cronômetro anda [passo] ms. */
    private fun fecharInsistente(passo: Long = 0): Resultado {
        var agora = 0L
        val cliente = Sigrh("usuario", "senha", { falso.linhas += it }, Cancelamento(),
            base = falso.servidor.url("").toString().trimEnd('/'), esperas = List(10) { 0L },
            relogio = SigrhFalso.RELOGIO, prazo = PRAZO_INSISTENTE, repetirForaDaRede = true,
            cronometro = { agora.also { agora += passo } })
        return runBlocking { cliente.fecharPonto() }
    }

    @Test
    fun `insistente repete fora do campus e fecha quando a rede volta`() {
        var vezes = 0
        // Bloqueado nas duas primeiras tentativas; na terceira, a tela do ponto aparece.
        falso.close()
        falso = SigrhFalso { p ->
            when {
                p.metodo == "GET" && p.caminho == LOGIN -> LOGIN_PAGINA
                p.metodo == "POST" && p.caminho == LOGIN -> PORTAL_PAGINA
                p.metodo == "POST" && p.caminho == PORTAL -> if (++vezes <= 2) BLOQUEADO else ABERTO
                p.metodo == "GET" && p.caminho == PONTO -> BLOQUEADO
                p.metodo == "GET" -> PORTAL_PAGINA
                else -> SUCESSO
            }
        }

        assertIs<Resultado.Sucesso>(fecharInsistente())
        assertEquals(2, falso.linhas.count { "falhou" in it })
        assertEquals(1, envios().size)
    }

    @Test
    fun `insistente tenta onze vezes uma por minuto`() {
        paginas["login"] = "<html>manutenção</html>"

        assertEquals(1, fecharInsistente().codigo)
        assertEquals(11, falso.linhas.count { "falhou" in it })
    }

    @Test
    fun `insistente para no prazo de 10 minutos`() {
        paginas["ponto"] = BLOQUEADO

        // Cada leitura do cronômetro anda 2 min (e as esperas do teste são 0): depois da 6ª
        // tentativa, já seriam 12 min.
        val r = fecharInsistente(passo = 120_000)

        assertIs<Resultado.ForaDaRede>(r)
        assertEquals(6, falso.linhas.count { "falhou" in it })
        assertTrue(falso.linhas.any { "passaria de 10 min" in it })
        assertTrue(envios().isEmpty())
    }

    @Test
    fun `insistente nao repete sem entrada aberta`() {
        paginas["ponto"] = FECHADO

        assertIs<Resultado.Recusado>(fecharInsistente())
        assertEquals(2, logins())
    }

    @Test
    fun `insistente nao repete envio incerto`() {
        paginas["saida"] = QUEDA

        assertIs<Resultado.EnvioIncerto>(fecharInsistente())
        assertEquals(1, envios().size)
    }

    @Test
    fun `sem credenciais`() {
        val r = runBlocking { falso.cliente(usuario = "", senha = "").fecharPonto() }

        assertIs<Resultado.Recusado>(r)
        assertTrue("não definidos" in falso.saida)
        assertTrue(falso.pedidos.isEmpty())
    }

    @Test
    fun `cancelar logo antes do envio final nao registra`() {
        // "Hora de entrada" é a última linha antes do envio final.
        val cancelamento = Cancelamento()

        val r = fechar(cancelamento) { if (it.startsWith("Hora de entrada")) cancelamento.cancelar() }

        assertEquals(Resultado.Cancelado, r)
        assertTrue(envios().isEmpty())
        assertFalse("saída registrada" in falso.saida)
    }
}
