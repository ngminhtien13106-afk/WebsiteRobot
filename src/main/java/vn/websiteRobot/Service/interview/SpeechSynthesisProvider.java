package vn.websiteRobot.Service.interview;

/**
 * Interface tổng quát cho engine TTS (chuẩn bị sẵn cho Giai đoạn 2:
 * cắm Edge-TTS, Piper hoặc Supertonic mà không sửa Controller).
 */
public interface SpeechSynthesisProvider {

  String providerName();

  byte[] synthesize(String text, String languageCode, double speed);
}
