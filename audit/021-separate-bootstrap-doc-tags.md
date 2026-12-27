# Separate bootstrap documentation tag groups

Scope: public JVM WebSocket endpoint factories. Added required blank KDoc lines between summary, parameters, return and throws groups for openTracked, listenLoopbackTracked and listenTlsTracked. Verified their code and public declarations are unchanged. The internal NativeBinaryWriter companion already follows opening-blank spacing and was left intact.

Source diff and repository preflight checked. No compiler, Detekt or consumer run; no signature/behavioral improvement claimed.
