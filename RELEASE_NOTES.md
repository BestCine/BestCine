## 🎬 BestCine v1.1.18 — Windows, macOS, Linux, Android & iOS

Player e cliente de mídia open-source multiplataforma configurável pelo usuário, baseado no projeto **[NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop)** sob licença **GPL-3.0**.

### 🌐 Portal Oficial de Downloads
👉 **https://bestcine.github.io**

### ✨ Novidades, Melhorias e Correções desta versão (v1.1.18)
- **Sincronização de perfis com a Conta Nuvio (PC, Celular, iOS e TV):**
  - Perfis agora sincronizam automaticamente entre todos os seus dispositivos quando a **Conta Nuvio** está conectada em *Configurações → Serviços → Rastreamento* (incluindo criação, edição, remoção, seleção e verificação de PIN);
  - **Compatibilidade completa de avatares:** avatares do catálogo do BestCine passam a sincronizar automaticamente com imagem entre PC, celular, site e TV, e avatares do catálogo da Conta Nuvio também são exibidos corretamente;
  - **Atualização automática entre dispositivos:** corrigida a inicialização da sessão antes do carregamento de perfis na abertura do app e adicionada atualização automática ao retornar ao aplicativo, no sync periódico, na tela *"Quem está assistindo?"* e nos menus de troca de perfil;
  - O **Controle Parental** de cada perfil continua preservado localmente no dispositivo sem ser sobrescrito pela nuvem.
- **Correção de `"Reprodução indisponível"` e episódios sincronizados (iOS, Android e Desktop):**
  - Corrigido o mapeamento de episódios com numeração absoluta (ex.: animes sincronizados como temporada única `S01E61` quando os metadados dividem a obra em múltiplas temporadas), resolvendo automaticamente para a temporada e o episódio corretos;
  - Corrigida a validação de disponibilidade e abertura de fontes ao retomar itens diretamente de *Continuar assistindo*, incluindo ajustes de rede e compatibilidade no iOS.
- **Correção visual na aba TV (Windows, macOS e Linux):**
  - Corrigido o menu flutuante de troca de perfis que ficava cortado atrás do player de vídeo embutido na aba **TV**; agora o menu flutua acima do vídeo sem pausar nem interromper a reprodução.
- **Persistência de login após atualizações:**
  - Mantida a persistência das sessões de **Trakt**, **Simkl** e **Conta Nuvio** ao atualizar o aplicativo em todas as plataformas.

### 📦 Instaladores desta versão
- **Windows PC (x64):** `BestCine-Windows-x64-1.1.18.msi`
- **macOS Apple Silicon (M1–M4):** `BestCine-macOS-arm64-1.1.18.dmg`
- **macOS Intel:** `BestCine-macOS-x86_64-1.1.18.dmg`
- **Linux (x64):** `BestCine-Linux-x86_64-1.1.18.AppImage`
- **Android Celular/Tablet:** `BestCine-Android-universal-1.1.18.apk`
- **iOS (iPhone / iPad — SideStore / AltStore / Sideloadly / TrollStore):** `BestCine-iOS-1.1.18.ipa`

> **Créditos (GPL-3.0):** Baseado no projeto open-source [NuvioMedia / NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) (Tapframe e contribuidores). O BestCine é um projeto independente e não é afiliado ao Nuvio.
