# Protocolo host (Redmi / Azahar) <-> cliente (J7 Prime)

Todo por UDP sobre Wi-Fi. El cliente usa UN socket (puerto efímero) y manda todo al
puerto 5001 del host. El host responde con el video a la IP:puerto de origen del HELLO.
Enteros en big-endian.

## Cliente -> host (host escucha en UDP 5001)

| Tipo | Bytes | Formato |
|------|-------|---------|
| 1 HELLO   | 1  | `[1]`. Se manda al conectar y cada 500 ms si no hay otro tráfico (keepalive). El host registra/actualiza el destino y manda un IDR. |
| 2 TOUCH   | 10 | `[2][seq u32][state u8][x u16][y u16]`. state 1 = tocando/moviendo, 0 = soltó. x 0..319, y 0..239. El host descarta paquetes con `seq` menor al último visto. |
| 3 REQ_IDR | 1  | `[3]`. El cliente perdió datos: forzar keyframe ya (el cliente limita a 10/s). |

Si el host no recibe nada del cliente en ~3 s, deja de transmitir.

## Host -> cliente (video de la pantalla inferior, 320x240)

Cada frame H.264 (Annex B) se parte en fragmentos de hasta 1200 bytes de payload:

    [frameId u32][fragIdx u16][fragCount u16][flags u8][payload...]

- `frameId`: incrementa en 1 por frame (con wrap).
- Todos los fragmentos pesan 1200 bytes excepto el último. fragCount <= 200.
- `flags` bit 0 = keyframe (IDR).
- Cada keyframe DEBE llevar SPS+PPS delante (en el mismo frame).
- Sin retransmisiones: si falta un fragmento, el cliente descarta el frame y pide IDR.

## Ajustes recomendados del encoder en el host (latencia mínima)

- video/avc, Baseline, 320x240, 60 fps (o los fps reales de Azahar).
- CBR ~1.5–2.5 Mbps, sin B-frames, KEY_I_FRAME_INTERVAL grande; keyframes a demanda
  con `PARAMETER_KEY_REQUEST_SYNC_FRAME`.
- `KEY_LOW_LATENCY=1`, `KEY_PRIORITY=0`, `KEY_OPERATING_RATE` alto.
- Entrada por Surface (renderizar la textura de la pantalla inferior directo al encoder).
- WifiLock en modo FULL_LOW_LATENCY en el Redmi.
