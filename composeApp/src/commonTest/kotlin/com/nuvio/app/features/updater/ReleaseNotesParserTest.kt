package com.nuvio.app.features.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ReleaseNotesParserTest {
    @Test
    fun parsesBestCineReleaseNotesWithoutRawMarkdownClutter() {
        val raw = """
            ## 🎬 BestCine v1.1.19 — Windows, macOS, Linux, Android & iOS

            Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

            ### 🌐 Portal Oficial de Downloads
            👉 **https://bestcine.github.io**

            ### ✨ Novidades, Melhorias e Correções desta versão (v1.1.19)
            - **Nova aba "⚽ Jogos de hoje" na TV ao Vivo:**
              - Consulte a programação esportiva do dia diretamente na aba TV, com horários, campeonatos, informações do guia e busca ou abertura rápida do canal correspondente.
            - **Picture-in-Picture (PiP) aprimorado no iOS (iPhone e iPad):**
              - Reativado o botão de janela flutuante (PiP) nos controles do player, com detecção adequada para transmissões ao vivo.
            - **Login mais confiável e sincronização ampliada na Conta Nuvio:**
              - Adicionado retorno automático alternativo no login do computador e do iOS caso o navegador demore para concluir o redirecionamento local;
              - Sincronização ampliada com a **Conta Nuvio** para incluir **Coleções** e credenciais de provedores **MDBList / TMDB**.

            ### 📦 Instaladores desta versão
            - **Windows PC (x64):** `BestCine-Windows-x64-1.1.19.msi`
            - **Android Celular/Tablet:** `BestCine-Android-universal-1.1.19.apk`

            > **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
        """.trimIndent()

        val parsed = ReleaseNotesParser.parse(
            rawNotes = raw,
            fallbackTitle = "BestCine v1.1.19 — Windows, macOS, Linux, Android & iOS",
            fallbackTag = "v1.1.19",
        )

        assertEquals("BestCine v1.1.19", parsed.cleanTitle)
        assertEquals(3, parsed.items.size)

        val first = parsed.items[0]
        assertEquals("⚽", first.icon)
        assertEquals("Nova aba \"Jogos de hoje\" na TV ao Vivo", first.title)
        assertTrue(first.subItems.isEmpty())
        assertTrue(first.bodySpans.joinToString("") { it.text }.startsWith("Consulte a programação"))

        val second = parsed.items[1]
        assertEquals("📺", second.icon)
        assertEquals("Picture-in-Picture (PiP) aprimorado no iOS (iPhone e iPad)", second.title)

        val third = parsed.items[2]
        assertEquals("🔐", third.icon)
        assertEquals(2, third.subItems.size)
        val mergedThirdText = third.subItems.flatten().joinToString("") { it.text }
        assertTrue(mergedThirdText.contains("Conta Nuvio"))
        assertFalse(mergedThirdText.contains("**"))

        val allRenderedText = parsed.items.flatMap { item ->
            listOfNotNull(item.title) +
                item.bodySpans.map { it.text } +
                item.subItems.flatten().map { it.text }
        }.joinToString("\n")
        assertFalse(allRenderedText.contains("##"))
        assertFalse(allRenderedText.contains("**"))
        assertFalse(allRenderedText.contains("`"))
        assertFalse(allRenderedText.contains("bestcine.github.io"))
        assertFalse(allRenderedText.contains(".msi"))
        assertFalse(allRenderedText.contains(".apk"))

        val creditFooter = assertNotNull(parsed.creditFooter)
        assertTrue(creditFooter.contains("NuvioMedia / NuvioDesktop"))
        assertFalse(creditFooter.contains("https://"))
    }

    @Test
    fun parsesSimpleBulletsAndInlineLinksCleanly() {
        val raw = """
            - **Correção rápida:** Ajustado `[erro]` no [Player Interno](https://example.com/docs) com `cache`.
            - Melhorado o carregamento de legendas em dispositivos lentos.
        """.trimIndent()

        val parsed = ReleaseNotesParser.parse(
            rawNotes = raw,
            fallbackTitle = "",
            fallbackTag = "v1.1.20",
        )

        assertEquals("BestCine v1.1.20", parsed.cleanTitle)
        assertEquals(2, parsed.items.size)
        assertEquals("Correção rápida", parsed.items[0].title)
        val firstBody = parsed.items[0].bodySpans.joinToString("") { it.text }
        assertFalse(firstBody.contains("https://"))
        assertFalse(firstBody.contains("`"))
        assertTrue(firstBody.contains("Player Interno"))
        assertTrue(firstBody.contains("cache"))
    }
}
