## 🎬 BestCine v1.1.21 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.21)
- **Filtros rápidos persistentes na seleção de fontes:**
  - Adicionados filtros rápidos de fontes nas telas de Computador (Windows, macOS e Linux), Celular e Tablet (Android e iOS), salvando automaticamente suas preferências entre sessões.
- **Metadados e enriquecimento TMDB aprimorados:**
  - Corrigido o comportamento em que títulos sem vínculo direto no TMDB exibiam o identificador bruto (`tt...`) no lugar do nome real;
  - Adicionada busca inteligente por título/ano e detecção de sub-temporadas no TMDB, trazendo capa da temporada, imagem de fundo, sinopse em português e títulos/miniaturas dos episódios em PT-BR;
  - Normalização do tipo de catálogo (`movie`/`series`) e tradução do catálogo *"Featured"* do Cinemeta para **"Destaques"**.
- **Calibração automática de relógio na autenticação:**
  - Sincronização automática do deslocamento de relógio via cabeçalho HTTP `Date:` de respostas HTTPS confiáveis, evitando erros de acesso (`403`) em aparelhos com data ou hora desajustadas.
- **Reprodução, retomada e controles no Computador:**
  - Maior estabilidade de retomada após travamentos ou oscilações de rede no player Android, proxy local Desktop e bridges nativas (`mpv` em Windows, macOS, Linux e iOS);
  - Melhorias na navegação e foco com controle/gamepad no Computador.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas.

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.21.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.21.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.21.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.21.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.21.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.21.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
