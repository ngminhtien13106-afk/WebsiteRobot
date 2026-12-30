package vn.websiteRobot.Service.interview;

import org.springframework.stereotype.Component;

import vn.websiteRobot.Service.TTSService;

@Component
public class SupertonicSpeechProvider implements SpeechSynthesisProvider {

  private final TTSService ttsService;

  public SupertonicSpeechProvider(TTSService ttsService) {
    this.ttsService = ttsService;
  }

  @Override
  public String providerName() {
    return "supertonic-gateway";
  }

  @Override
  public byte[] synthesize(String text, String languageCode, double speed) {
    return ttsService.generateSpeech(text, languageCode, speed);
  }
}
