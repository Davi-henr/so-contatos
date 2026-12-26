# Só Contatos — Bloqueador de Chamadas e Silenciador de SMS (Android)

Aplicativo Android próprio, **100% offline, sem anúncios e sem depender de terceiros** (Android 10 ou superior):

- **Bloqueia automaticamente chamadas** de qualquer número que **não esteja salvo nos seus Contatos** (incluindo opção para números privados/ocultos), usando a API oficial `CallScreeningService` sem substituir o seu app de Telefone padrão.
- **Silencia e apaga automaticamente notificações de SMS** de remetentes que **não estejam salvos nos seus Contatos**, mantendo os SMS salvos normalmente dentro do **Google Mensagens / Samsung Mensagens** (assim você não perde códigos de banco, Gov.br ou entregas caso precise consultar depois).
- **Extras no app:**
  - Botão para **pausar bloqueios por 30 minutos** (útil quando estiver esperando entregador ou ligação importante).
  - **Exceções liberadas (Whitelist)** para liberar números ou remetentes específicos sem precisar salvar na agenda.
  - **Histórico recente** mostrando chamadas bloqueadas e notificações de SMS silenciadas.

---

## Como gerar e baixar o `.apk` pelo GitHub

Este projeto já inclui o fluxo automático em `.github/workflows/build-apk.yml`:

1. Suba todos os arquivos desta pasta (incluindo a pasta `.github`) para um repositório no seu GitHub na branch `main`.
2. O **GitHub Actions** vai compilar e assinar o aplicativo automaticamente em cerca de **2 minutos**.
3. Pelo navegador do celular, abra a página do seu repositório no GitHub, toque em **Releases** e baixe o arquivo **`SoContatos.apk`**.

---

## Como ativar no celular após instalar o `SoContatos.apk`

Abra o app **Só Contatos** e toque nos 3 botões da tela inicial:

1. **Permitir leitura de Contatos:** permite checar localmente quem está na sua agenda.
2. **Definir como Filtro de Chamadas:** marque **Só Contatos** como app padrão de *Identificador de chamadas e spam*.
3. **Permitir silenciar notificações SMS:** ative **Só Contatos** na tela de *Acesso a notificações*.

> **Dica para Android 13, 14 e 15 ("Configuração restrita"):**
> Por segurança, quando um `.apk` é instalado fora da Play Store, o Android desabilita a chave de *Acesso a notificações* na primeira vez. Para destravar:
> 1. Toque no botão de ajuda dentro do próprio app (*"O botão 3 apareceu bloqueado? Toque aqui"*) -> **Abrir informações do app**.
> 2. Toque nos **3 pontinhos** no canto superior direito da tela de informações do app.
> 3. Toque em **Permitir configurações restritas** e confirme sua digital/PIN.
> 4. Volte ao app e ative o botão 3 normalmente!
