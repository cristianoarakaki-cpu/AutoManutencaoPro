# AutoManutencaoPro
Atualizações do AutoManutenção Pro para Android.

O código-fonte neste repositório corresponde ao aplicativo **Garagem em Dia**.


Aplicativo Android em português para controlar manutenções de carros, caminhões, motos, vans, ônibus e outros veículos. Funciona offline e guarda os registros no próprio dispositivo.

## Como usar

1. Cadastre o veículo com nome, tipo e quilometragem atual.
2. Em **Registrar manutenção**, selecione o serviço e informe a data e a quilometragem. Custo e observações são opcionais.
3. Informe a próxima data, a próxima quilometragem ou ambas, de acordo com o plano de manutenção do veículo.
4. Atualize a quilometragem do veículo para acompanhar os vencimentos por uso. A tela sinaliza o serviço como próximo quando faltam até 30 dias ou 500 km. Com dois limites, vale o primeiro a ser atingido.

O histórico pode ser editado na tela de cada veículo. O aviso aparece no aplicativo. O vencimento é calculado com base no último registro de cada serviço, por data e quilometragem.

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
