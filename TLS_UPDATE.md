# Vesta AI 1.2.1

Android network security config trusts the bundled official root CA only for ngw.devices.sberbank.ru and api.giga.chat, alongside system roots. User-installed CAs are no longer trusted for these domains. Hostname and TLS validation remain enabled.

The GitHub workflow downloads the root from the URL published in https://developers.sber.ru/docs/ru/gigachat/certificates using verified HTTPS only. It checks subject, CA flag, expiry and self-signature. No independently verified fingerprint is available in this environment. Review the logged fingerprint against an official copy. If download fails, obtain the official PEM root on a computer and commit it as VestaAI-v0.1-source/VestaAI-v0.1/app/src/main/res/raw/gigachat_root_ca.crt; rerun the workflow. No certificate needs to be installed on the phone. Never bypass TLS.

Actual certificate download and Android build were not tested here (DNS unavailable). No API key is included. Diagnostic code is unchanged.
