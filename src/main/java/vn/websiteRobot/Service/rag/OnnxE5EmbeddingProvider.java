package vn.websiteRobot.Service.rag;

import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;

/**
 * Embedding Provider ưu tiên cho máy 8 GB RAM (~150-250 MB):
 * Chạy multilingual-e5-small (ONNX int8, 384 chiều) ngay trong JVM.
 * Tự gắn tiền tố bắt buộc của họ E5: "passage: " và "query: ", mean pooling + chuẩn hóa L2.
 */
@Component
public class OnnxE5EmbeddingProvider implements EmbeddingProvider {

  private static final Logger log = LoggerFactory.getLogger(OnnxE5EmbeddingProvider.class);
  private static final List<String> MODEL_CANDIDATES = List.of(
      "model_quantized.onnx",
      "model_int8.onnx",
      "model.onnx");

  private final Path modelDir;
  private final Object initLock = new Object();

  private volatile boolean initAttempted = false;
  private volatile boolean ready = false;
  private volatile String resolvedModelFile = "multilingual-e5-small-int8";

  private OrtEnvironment env;
  private OrtSession session;
  private HuggingFaceTokenizer tokenizer;
  private Set<String> inputNames = Set.of();

  public OnnxE5EmbeddingProvider(RagProperties properties) {
    this.modelDir = Path.of(properties.getOnnxDir());
  }

  @Override
  public String providerId() {
    return "onnx";
  }

  @Override
  public String modelName() {
    return resolvedModelFile;
  }

  @Override
  public boolean isAvailable() {
    if (!initAttempted) {
      initialize();
    }
    return ready;
  }

  @Override
  public float[] embedPassage(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    return embedInternal("passage: " + text.trim());
  }

  @Override
  public float[] embedQuery(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    return embedInternal("query: " + text.trim());
  }

  private void initialize() {
    synchronized (initLock) {
      if (initAttempted) {
        return;
      }
      initAttempted = true;

      Path tokenizerPath = modelDir.resolve("tokenizer.json");
      Path modelPath = findModelFile();

      if (modelPath == null || !Files.isRegularFile(tokenizerPath)) {
        log.info("ONNX E5 chưa có file model/tokenizer tại '{}' (chạy scripts/download-e5-onnx.ps1 để kích hoạt).",
            modelDir.toAbsolutePath());
        ready = false;
        return;
      }

      try {
        this.env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        int threads = Math.min(4, Math.max(1, Runtime.getRuntime().availableProcessors()));
        opts.setIntraOpNumThreads(threads);
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);

        this.session = env.createSession(modelPath.toAbsolutePath().toString(), opts);
        this.inputNames = session.getInputNames();
        this.tokenizer = HuggingFaceTokenizer.newInstance(
            tokenizerPath,
            Map.of("maxLength", "512", "truncation", "true"));
        this.resolvedModelFile = "multilingual-e5-small-int8 (" + modelPath.getFileName() + ")";
        this.ready = true;
        log.info("Đã khởi tạo ONNX E5 Embedding Provider từ '{}' (inputs={}).",
            modelPath.toAbsolutePath(), inputNames);
      } catch (Throwable t) {
        log.warn("Không thể khởi tạo ONNX E5 Embedding Provider, sẽ tự chuyển sang provider dự phòng: {}",
            t.getMessage());
        closeResources();
        this.ready = false;
      }
    }
  }

  private Path findModelFile() {
    if (!Files.isDirectory(modelDir)) {
      return null;
    }
    for (String candidate : MODEL_CANDIDATES) {
      Path p = modelDir.resolve(candidate);
      if (Files.isRegularFile(p)) {
        return p;
      }
    }
    return null;
  }

  private float[] embedInternal(String prefixedText) {
    if (!isAvailable()) {
      return null;
    }

    Encoding encoding = tokenizer.encode(prefixedText);
    long[] inputIds = encoding.getIds();
    long[] attentionMask = encoding.getAttentionMask();
    long[] typeIds = encoding.getTypeIds();
    int seqLen = inputIds.length;
    if (seqLen == 0) {
      return null;
    }

    long[] shape = new long[] { 1, seqLen };
    Map<String, OnnxTensor> inputs = new HashMap<>();

    try {
      inputs.put("input_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), shape));
      if (inputNames.contains("attention_mask")) {
        inputs.put("attention_mask", OnnxTensor.createTensor(env, LongBuffer.wrap(attentionMask), shape));
      }
      if (inputNames.contains("token_type_ids")) {
        long[] safeTypes = (typeIds != null && typeIds.length == seqLen) ? typeIds : new long[seqLen];
        inputs.put("token_type_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(safeTypes), shape));
      }

      try (OrtSession.Result result = session.run(inputs)) {
        Object output = result.get(0).getValue();
        float[] pooled;
        if (output instanceof float[][][] tokenEmbeddings && tokenEmbeddings.length > 0) {
          pooled = meanPool(tokenEmbeddings[0], attentionMask);
        } else if (output instanceof float[][] sentenceEmbeddings && sentenceEmbeddings.length > 0) {
          pooled = sentenceEmbeddings[0];
        } else {
          throw new IllegalStateException("Đầu ra ONNX không đúng định dạng 2D/3D float tensor");
        }
        return EmbeddingProvider.l2Normalize(pooled);
      }
    } catch (Exception e) {
      log.warn("Lỗi suy luận ONNX E5: {}", e.getMessage());
      return null;
    } finally {
      for (OnnxTensor tensor : inputs.values()) {
        try {
          tensor.close();
        } catch (Exception ignored) {
          // Bỏ qua lỗi giải phóng tensor
        }
      }
    }
  }

  private float[] meanPool(float[][] tokenEmbeddings, long[] attentionMask) {
    int seqLen = Math.min(tokenEmbeddings.length, attentionMask.length);
    if (seqLen == 0) {
      return new float[0];
    }
    int dim = tokenEmbeddings[0].length;
    double[] sum = new double[dim];
    double validTokens = 0.0;

    for (int t = 0; t < seqLen; t++) {
      if (attentionMask[t] <= 0) {
        continue;
      }
      validTokens += 1.0;
      float[] vec = tokenEmbeddings[t];
      for (int d = 0; d < dim; d++) {
        sum[d] += vec[d];
      }
    }

    double denom = Math.max(1.0, validTokens);
    float[] pooled = new float[dim];
    for (int d = 0; d < dim; d++) {
      pooled[d] = (float) (sum[d] / denom);
    }
    return pooled;
  }

  @PreDestroy
  public void closeResources() {
    if (session != null) {
      try {
        session.close();
      } catch (Exception ignored) {
      }
      session = null;
    }
    if (tokenizer != null) {
      try {
        tokenizer.close();
      } catch (Exception ignored) {
      }
      tokenizer = null;
    }
  }
}
