import 'dart:async';
import 'dart:io';
import 'dart:math' as math;
import 'dart:typed_data';

import 'package:just_audio/just_audio.dart';

/// Writes a short triple-beep WAV into the system temp directory (cached
/// after the first write) and returns its path. Used as the sleep-timer
/// expiry chime.
Future<String> chimeWavPath() async {
  final dir = Directory.systemTemp;
  final file = File('${dir.path}/audiobool_chime.wav');
  if (await file.exists()) return file.path;
  await file.writeAsBytes(_beepWav(), flush: true);
  return file.path;
}

/// Plays the chime through an independent just_audio player so it never
/// disturbs the loaded audiobook source.
Future<void> playChimeWithJustAudio() async {
  try {
    final path = await chimeWavPath();
    final chimePlayer = AudioPlayer();
    await chimePlayer.setFilePath(path);
    await chimePlayer.play();
    Timer(const Duration(milliseconds: 1500), () async {
      try {
        await chimePlayer.dispose();
      } catch (_) {}
    });
  } catch (_) {
    // The chime is best-effort; never interrupt playback for it.
  }
}

/// Generates a 44.1 kHz 16-bit mono WAV with three soft 880 Hz beeps.
Uint8List _beepWav() {
  const sampleRate = 44100;
  const beepHz = 880.0;
  const beepSamples = sampleRate * 140 ~/ 1000;
  const gapSamples = sampleRate * 130 ~/ 1000;
  const beepCount = 3;
  final dataLen = beepCount * (beepSamples + gapSamples) * 2;
  final bytes = ByteData(44 + dataLen);

  void writeAscii(int offset, String text) {
    for (var i = 0; i < text.length; i++) {
      bytes.setUint8(offset + i, text.codeUnitAt(i));
    }
  }

  writeAscii(0, 'RIFF');
  bytes.setUint32(4, 36 + dataLen, Endian.little);
  writeAscii(8, 'WAVE');
  writeAscii(12, 'fmt ');
  bytes.setUint32(16, 16, Endian.little);
  bytes.setUint16(20, 1, Endian.little); // PCM
  bytes.setUint16(22, 1, Endian.little); // mono
  bytes.setUint32(24, sampleRate, Endian.little);
  bytes.setUint32(28, sampleRate * 2, Endian.little); // byte rate
  bytes.setUint16(32, 2, Endian.little); // block align
  bytes.setUint16(34, 16, Endian.little); // bits per sample
  writeAscii(36, 'data');
  bytes.setUint32(40, dataLen, Endian.little);

  var offset = 44;
  for (var beep = 0; beep < beepCount; beep++) {
    for (var i = 0; i < beepSamples; i++) {
      final envelope = math.sin(math.pi * i / beepSamples);
      final sample =
          math.sin(2 * math.pi * beepHz * i / sampleRate) * envelope;
      bytes.setInt16(offset, (sample * 12000).round(), Endian.little);
      offset += 2;
    }
    for (var i = 0; i < gapSamples; i++) {
      bytes.setInt16(offset, 0, Endian.little);
      offset += 2;
    }
  }
  return bytes.buffer.asUint8List();
}