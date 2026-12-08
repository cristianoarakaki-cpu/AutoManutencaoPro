# AutoManutencaoPro
Atualizações do AutoManutenção Pro para Android.

O código-fonte neste repositório corresponde ao aplicativo **Garagem em Dia**.


Aplicativo Android em português para controlar manutenções de carros, caminhões, motos, vans, ônibus e outros veículos. Funciona offline e guarda os registros no próprio dispositivo.

## Como usar

1. Cadastre o veículo com nome, tipo e quilometragem atual.
2. Em **Registrar manutenção**, selecione o serviço e informe a data e a quilometragem. Custo e observações são opcionais.
3. Informe a próxima data, a próxima quilometragem ou ambas, de acordo com o plano de manutenção do veículo.
4. Atualize a quilometragem do veículo para acompanhar os vencimentos por uso. A tela sinaliza o serviço como próximo quando faltam até 30 dias ou 500 km. Com dois limites, vale o primeiro a ser atingido.

O histórico pode ser editado na tela de cada veículo. O vencimento é calculado com base no último registro de cada serviço, por data e quilometragem.

Para apagar um serviço, abra **Ver manutenções**, localize o registro em **Histórico** ou **Vencimentos**, toque em **Excluir registro** e confirme. O painel recalcula os próximos vencimentos com base nos registros que ficaram.

Para excluir um veículo, abra **Ver manutenções → Opções → Excluir veículo** e confirme. A exclusão remove a foto e o histórico desse veículo.

Quando passar da data, ou quando o hodômetro atingir o limite, o serviço aparece em **Ver pendências vencidas** na garagem. O app mostra os dias de atraso ou a quilometragem acima do limite. Use **Registrar serviço realizado** quando a manutenção for feita. A pendência anterior é substituída pelo próximo prazo, se houver, e o serviço antigo permanece no histórico.

## Foto do veículo

Na garagem, abra **Ver manutenções** e toque em **Adicionar foto**. Escolha uma imagem no seletor do Android. A foto fica armazenada no próprio celular e aparece no cartão e na ficha do veículo. Use **Gerenciar foto** para trocar ou remover a imagem.

Na ficha, use **Vencimentos** para consultar os próximos serviços e **Histórico** para ver os registros já lançados.

## Lembretes no celular

Na tela inicial do app, abra **Ajustes → Configurar notificações** e permita os avisos do Garagem em Dia. No Android 13 ou superior, a permissão precisa ser concedida antes de o app poder avisar. Na garagem, um cartão de destaque leva à ficha do veículo que exige atenção. No Android, o canal **Manutenções vencidas** tem prioridade alta, enquanto **Lembretes de manutenção** controla os avisos de rotina. Se você desligar **Lembretes de manutenção**, todos os lembretes de serviço ficam desativados. Os avisos de **Novas versões** têm um ajuste separado.

O app verifica os vencimentos ao abrir, após salvar alterações e periodicamente em segundo plano. Enquanto houver manutenções vencidas ou na faixa de até 30 dias ou 500 km, o lembrete é renovado diariamente, mesmo após dispensar o aviso do dia anterior. Uma manutenção que entra nessa faixa ou passa a estar vencida pode gerar um novo aviso no mesmo dia. O Android define a hora de execução em segundo plano. O cálculo usa a quilometragem cadastrada no app.

Com o indicador de notificações ativado no celular, o ícone do app mostra um ponto ou contador enquanto existir um aviso de manutenção ativo. O formato depende do iniciador do aparelho. Abrir o aviso mantém a notificação ativa. Se o aparelho permitir dispensá-la, o app a repõe sem som na próxima checagem enquanto houver pendência. Em **Ajustes → Configurar notificações**, confira se há um lembrete ativo com indicador habilitado e abra os ajustes do Android.

## Backup e restauração

Em **Ajustes → Backup e restauração**, toque em **Exportar backup** e escolha onde salvar o ZIP. O arquivo contém veículos, fotos e histórico. Ao trocar de celular, abra **Restaurar backup**, selecione o ZIP e confirme. A restauração substitui os veículos e registros deste aparelho após validar o arquivo. As preferências de notificações e atualizações ficam no aparelho.

## Manutenções recorrentes

Em **Registrar manutenção**, informe um intervalo em meses, em quilômetros ou nos dois. O app calcula os limites a partir da data e do hodômetro do serviço registrado. No próximo registro do mesmo serviço para o mesmo veículo, deixe os intervalos em branco para reutilizar os últimos, ou informe **0** para desativar o intervalo correspondente. Um vencimento manual tem prioridade no registro em que for informado.

## Previsão de vencimento por uso

Na ficha do veículo, toque em **Atualizar hodômetro** e registre a leitura atual. Com leituras que mostrem uso ao longo de pelo menos sete dias, o app pode estimar quando o veículo atingirá o limite de quilometragem de uma manutenção. O cálculo usa até 90 dias de leituras, exige uma leitura recente e aparece em **Vencimentos** quando o limite por uso pode chegar antes do prazo por data.

A projeção muda conforme o ritmo de uso. Os avisos de vencimento continuam usando a data programada e o hodômetro registrado.

## Cotar serviços

Na ficha do veículo, abra **Orçamentos**, ou toque em **Cotar serviço** em um vencimento para preencher o nome do serviço. Informe cidade, bairro ou CEP. **Pergunte ao Maps** monta a pergunta, copia o texto e abre o Google Maps. Se a função estiver disponível na sua conta, toque nela e cole a pergunta. **Buscar oficinas no Maps** abre uma pesquisa por categoria de oficina e região, com o CEP formatado. **Pedir orçamento no WhatsApp** abre uma mensagem para você revisar e enviar ao número da oficina.

Registre o valor total, os itens incluídos e, se desejar, a nota e o número de avaliações que encontrou. **Mais em conta** ordena pelo total. **Mais bem avaliadas** considera a nota e a quantidade de avaliações. **Melhor custo-benefício** ordena pelo preço entre oficinas com nota de pelo menos 4,0 e 10 avaliações. Os preços e as notas comparados são os que você registrou. Os orçamentos ficam no celular e acompanham o backup da garagem.

## Atualizações pelo GitHub

Na tela inicial, abra **Ajustes → Atualizações do app**. Ative **Atualização automática** para baixar um novo APK em segundo plano quando o app encontrar uma versão estável mais recente. A opção começa desativada, e a checagem de versões continua disponível mesmo com ela desligada.

Toque em **Verificar agora** para consultar o GitHub imediatamente. Quando houver um APK pronto, toque em **Instalar APK baixado**. O Android pode pedir permissão para instalar apps dessa fonte e sempre solicita confirmação no instalador. **Ver versões no GitHub** abre a página de download manual.

Instalar por cima da versão anterior, com o mesmo certificado e pacote, mantém a garagem e o histórico. Para obter essa opção a partir de uma versão anterior à 1.2.0, faça a primeira atualização pelo APK da release.

## Android e compilação

[Baixar o APK de teste](downloads/garagem-em-dia.apk).

O APK exige Android 8.0 ou superior. Para compilar, use JDK 17 ou superior, plataforma Android 35 e Build Tools 35.0.0. O script requer Bash e zip.

Defina `ANDROID_SDK_ROOT` ou `ANDROID_HOME`, `APK_KEYSTORE`, `APK_KEY_ALIAS` e `APK_STORE_PASSWORD` no ambiente e execute:

```sh
./build.sh
```

O APK assinado sai em `build/garagem-em-dia.apk`. Use o mesmo certificado para assinar futuras atualizações do mesmo aplicativo. Guarde o keystore e suas senhas em local seguro fora do repositório. A chave SSH do GitHub é independente da assinatura Android.

## Licença

MIT. Consulte [LICENSE](LICENSE).
