package vn.websiteRobot.Service.interview;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * Ngân hàng câu hỏi phỏng vấn khung lưu sẵn phía backend theo 4 ngành nghề và 4 ngôn ngữ.
 * Mỗi câu kèm bản dịch tiếng Việt (phụ đề 2 lớp), 3 gợi ý ý chính và câu hỏi xoáy dự phòng.
 */
@Component
public class InterviewQuestionBank {

  public record FrameworkQuestion(
      String id,
      String industry,
      String language,
      String questionText,
      String vietnameseTranslation,
      List<String> hints,
      String followUpPrompt,
      String sampleImprovedAnswer) {
  }

  private final Map<String, Map<String, List<FrameworkQuestion>>> bank;

  public InterviewQuestionBank() {
    this.bank = Map.of(
        "IT", buildItQuestions(),
        "MARKETING", buildMarketingQuestions(),
        "ADMIN_CS", buildAdminCsQuestions(),
        "GENERAL", buildGeneralQuestions());
  }

  public List<FrameworkQuestion> getQuestions(String industry, String language, String level) {
    String normIndustry = normalizeIndustry(industry);
    String normLang = normalizeLanguage(language);
    List<FrameworkQuestion> base = bank
        .getOrDefault(normIndustry, bank.get("GENERAL"))
        .getOrDefault(normLang, bank.get("GENERAL").get("vi-VN"));

    List<FrameworkQuestion> selected = new ArrayList<>(base);
    // Điều chỉnh nhẹ câu hỏi thứ 4 nếu là Senior để đi sâu vào kiến trúc / quyết định trade-off
    if ("SENIOR".equalsIgnoreCase(level) && selected.size() >= 4) {
      FrameworkQuestion last = selected.get(3);
      String seniorNote = switch (normLang) {
        case "en-US" -> " Focus on the trade-offs you weighed before deciding.";
        case "ja-JP" -> " 判断時のトレードオフも含めて教えてください。";
        case "ko-KR" -> " 결정 과정에서 고려한 트레이드오프도 함께 말씀해 주세요.";
        default -> " Bạn hãy nêu thêm đánh đổi bạn đã cân nhắc trước khi chốt phương án.";
      };
      selected.set(3, new FrameworkQuestion(
          last.id(),
          last.industry(),
          last.language(),
          last.questionText() + seniorNote,
          last.vietnameseTranslation() + " (Nhấn mạnh thêm các đánh đổi trước khi chốt phương án.)",
          last.hints(),
          last.followUpPrompt(),
          last.sampleImprovedAnswer()));
    }
    return selected;
  }

  public String normalizeIndustry(String industry) {
    if (industry == null) return "GENERAL";
    return switch (industry.trim().toUpperCase()) {
      case "IT", "TECH", "SOFTWARE" -> "IT";
      case "MARKETING", "SALES", "BUSINESS" -> "MARKETING";
      case "ADMIN_CS", "ADMIN", "CSKH", "OFFICE" -> "ADMIN_CS";
      default -> "GENERAL";
    };
  }

  public String normalizeLanguage(String language) {
    if (language == null) return "vi-VN";
    return switch (language.trim()) {
      case "en-US", "English", "en" -> "en-US";
      case "ja-JP", "Japanese", "ja" -> "ja-JP";
      case "ko-KR", "Korean", "ko" -> "ko-KR";
      default -> "vi-VN";
    };
  }

  private Map<String, List<FrameworkQuestion>> buildItQuestions() {
    return Map.of(
        "vi-VN", List.of(
            new FrameworkQuestion(
                "it-vi-1", "IT", "vi-VN",
                "Bạn hãy giới thiệu ngắn gọn về một dự án phần mềm gần nhất và phần việc bạn trực tiếp phụ trách.",
                "Giới thiệu dự án phần mềm gần nhất và vai trò trực tiếp của bạn.",
                List.of("Bối cảnh dự án & công nghệ chính", "Chức năng bạn tự xây dựng", "Kết quả đo được hoặc bài học rút ra"),
                "Trong dự án đó, phần kỹ thuật nào khiến bạn tốn thời gian xử lý nhất và bạn đã kiểm chứng kết quả ra sao?",
                "Trong dự án quản lý đặt lịch gồm 4 thành viên, tôi phụ trách xây dựng API xác thực và tối ưu truy vấn lịch trống bằng Spring Boot và MySQL. Tôi tách chỉ mục cho bảng lịch hẹn và thêm kiểm thử tự động, giúp thời gian phản hồi giảm từ 1,2 giây xuống dưới 250ms."),
            new FrameworkQuestion(
                "it-vi-2", "IT", "vi-VN",
                "Kể về một lỗi nghiêm trọng bạn từng gặp khi chạy thực tế hoặc kiểm thử. Bạn đã khoanh vùng nguyên nhân gốc như thế nào?",
                "Kể về một lỗi khó bạn đã điều tra và cách tìm nguyên nhân gốc.",
                List.of("Triệu chứng lỗi & mức độ ảnh hưởng", "Cách đọc log / tái hiện lỗi", "Biện pháp sửa và phòng tránh lặp lại"),
                "Sau khi sửa lỗi đó, bạn đã thêm kiểm thử hay cảnh báo nào để lỗi tương tự không tái diễn?",
                "Trước ngày demo, API tải tệp bị treo khi có nhiều yêu cầu đồng thời. Tôi kiểm tra log luồng và phát hiện kết nối HTTP không đặt timeout và chưa đóng stream. Tôi bổ sung timeout 30 giây và khối try-with-resources, sau đó chạy tải thử 50 yêu cầu liên tiếp đều ổn định."),
            new FrameworkQuestion(
                "it-vi-3", "IT", "vi-VN",
                "Khi đồng đội đề xuất một giải pháp kỹ thuật khác với hướng bạn chọn, bạn trao đổi thế nào để đi đến thống nhất?",
                "Cách bạn xử lý bất đồng quan điểm kỹ thuật trong nhóm.",
                List.of("Điểm khác nhau giữa hai phương án", "Tiêu chí so sánh khách quan (hiệu năng, bảo trì)", "Cách chốt phương án và kết quả nhóm"),
                "Cuối cùng nhóm chọn phương án nào và kết quả thực tế sau khi triển khai ra sao?",
                "Khi xây dựng luồng chat, đồng đội muốn dùng polling mỗi giây còn tôi đề xuất SSE. Tôi lập bảng so sánh tải server và độ trễ hiển thị trên 20 kết nối thử nghiệm. Nhóm thống nhất dùng SSE, giảm 70% số request thừa mà code vẫn gọn."),
            new FrameworkQuestion(
                "it-vi-4", "IT", "vi-VN",
                "Nếu được giao một tính năng mới nhưng yêu cầu ban đầu còn chưa rõ ràng, bước đầu tiên bạn sẽ làm gì?",
                "Cách bạn làm rõ yêu cầu kỹ thuật khi đề bài chưa đầy đủ.",
                List.of("Liệt kê điểm mơ hồ & trường hợp biên", "Đề xuất phương án mẫu để xác nhận", "Chia nhỏ mốc bàn giao"),
                "Bạn sẽ ưu tiên hỏi những câu hỏi cụ thể nào để tránh phải viết lại code giữa chừng?",
                "Tôi liệt kê các luồng chính, trường hợp lỗi biên và dữ liệu đầu vào chưa rõ, rồi trao đổi ngắn với người phụ trách kèm 1 bản phác thảo luồng xử lý. Khi chốt xong phạm vi tối thiểu, tôi chia nhỏ thành các đầu việc theo ngày để nhận phản hồi sớm.")),

        "en-US", List.of(
            new FrameworkQuestion(
                "it-en-1", "IT", "en-US",
                "Walk me through a recent software project and the exact technical part you owned.",
                "Hãy trình bày ngắn về một dự án phần mềm gần đây và phần kỹ thuật bạn trực tiếp đảm nhận.",
                List.of("In my recent project, I built...", "My specific ownership was...", "As a result, latency dropped by..."),
                "What was the hardest technical bottleneck in your part, and how did you measure the improvement?",
                "In a four-person booking web app, I owned the backend authentication and schedule search APIs using Spring Boot and MySQL. I added composite indexes and integration tests, which reduced search response time from 1.2 seconds to 220 milliseconds."),
            new FrameworkQuestion(
                "it-en-2", "IT", "en-US",
                "Tell me about a tough bug you investigated under time pressure. How did you isolate the root cause?",
                "Kể về một lỗi khó bạn phải xử lý gấp và cách bạn khoanh vùng nguyên nhân gốc.",
                List.of("First, I reproduced the issue by...", "Checking the logs revealed...", "To prevent regression, I added..."),
                "Once you fixed the bug, what safeguard or test did you put in place so it would not happen again?",
                "Two days before release, our file upload endpoint timed out under concurrent requests. I inspected thread dumps, reproduced the leak locally, and found unclosed HTTP streams. I enforced explicit timeouts and try-with-resources, then verified stability with 50 concurrent test uploads."),
            new FrameworkQuestion(
                "it-en-3", "IT", "en-US",
                "Describe a time you disagreed with a teammate on a technical decision. How did you resolve it?",
                "Kể về một lần bạn bất đồng với đồng đội về giải pháp kỹ thuật và cách giải quyết.",
                List.of("We compared two options based on...", "I built a quick benchmark...", "We aligned on..."),
                "What concrete evidence convinced the team, and how did the chosen approach perform afterward?",
                "A teammate favored short polling for live chat while I proposed Server-Sent Events. I ran a quick prototype comparing request volume and time-to-first-token. Seeing a 70 percent drop in idle requests, the team adopted SSE and shipped on schedule."),
            new FrameworkQuestion(
                "it-en-4", "IT", "en-US",
                "When requirements for a new feature are ambiguous, how do you clarify scope before coding?",
                "Khi yêu cầu tính năng mới còn mơ hồ, bạn làm rõ phạm vi như thế nào trước khi viết code?",
                List.of("I list edge cases and assumptions...", "I propose a minimal prototype...", "I confirm acceptance criteria..."),
                "Can you give a concrete example of an edge case you caught early by asking clarifying questions?",
                "I write down open assumptions and edge cases, then review a brief API contract with the stakeholder before coding. On my last task, clarifying empty-state behavior up front saved a full day of frontend rework.")),

        "ja-JP", List.of(
            new FrameworkQuestion(
                "it-ja-1", "IT", "ja-JP",
                "最近取り組んだ開発プロジェクトと、あなたが直接担当した範囲を簡潔に教えてください。",
                "Hãy giới thiệu ngắn gọn dự án phát triển gần đây và phạm vi bạn trực tiếp phụ trách.",
                List.of("私は主に〜を担当しました", "課題だった点は〜です", "その結果、〜が改善しました"),
                "担当された部分で最も技術的に難しかった点と、工夫した解決策を具体的に教えてください。",
                "4名の予約管理アプリ開発で、私はSpring BootによるAPI設計と検索処理の最適化を担当しました。データベースに適切なインデックスを追加しテストを整備した結果、応答時間を約1.2秒から0.25秒まで短縮できました。"),
            new FrameworkQuestion(
                "it-ja-2", "IT", "ja-JP",
                "開発中に発生した難しい不具合を、どのように原因特定して解決しましたか？",
                "Bạn đã xác định nguyên nhân và xử lý một lỗi khó trong quá trình phát triển như thế nào?",
                List.of("まずログを確認し、再現手順を特定しました", "根本原因は〜でした", "再発防止として〜を追加しました"),
                "修正後、同じ不具合が再発しないようにどのような対策を取りましたか？",
                "リリース直前に同時リクエストで処理が止まる不具合が発生しました。ログとスレッド状況を確認し、外部通信のタイムアウト未設定が原因と特定しました。タイムアウトと例外処理を追加し、負荷テストで安定動作を確認しました。"),
            new FrameworkQuestion(
                "it-ja-3", "IT", "ja-JP",
                "チーム内で技術的な意見が分かれたとき、どのように合意形成を行いましたか？",
                "Khi trong nhóm có ý kiến kỹ thuật khác nhau, bạn đã thống nhất bằng cách nào?",
                List.of("保守性と速度の観点で比較しました", "小さな検証を行い共有しました", "最終的に〜で合意しました"),
                "その判断によって、開発スケジュールや品質にどのような影響がありましたか？",
                "リアルタイム表示の方式で意見が分かれた際、通信量と実装コストを比較表にまとめ、小さな試作で検証しました。数値で共有したことで全員が納得し、予定通りに機能を公開できました。"),
            new FrameworkQuestion(
                "it-ja-4", "IT", "ja-JP",
                "仕様が曖昧な新機能を任された場合、実装前に何を確認しますか？",
                "Nếu được giao tính năng mới mà đặc tả chưa rõ, bạn sẽ xác nhận gì trước khi lập trình?",
                List.of("前提条件と例外ケースを整理します", "最小構成の案を提示して確認します", "認識のずれを早期に防ぎます"),
                "実際に確認したことで手戻りを防げた経験があれば教えてください。",
                "まず入力条件やエラー時の挙動など曖昧な点を箇条書きにし、簡単な画面イメージとAPI案を添えて担当者へ確認します。事前に認識を合わせることで、実装後の大きな手戻りを防ぐようにしています。")),

        "ko-KR", List.of(
            new FrameworkQuestion(
                "it-ko-1", "IT", "ko-KR",
                "최근에 진행한 소프트웨어 프로젝트와 본인이 직접 맡은 역할을 간단히 소개해 주세요.",
                "Hãy giới thiệu ngắn dự án phần mềm gần đây và vai trò bạn trực tiếp đảm nhận.",
                List.of("저는 주로 ~ 기능을 담당했습니다", "성능/구조 문제를 해결하기 위해...", "그 결과 ~가 개선되었습니다"),
                "본인이 맡은 부분에서 가장 어려웠던 기술적 문제와 검증 결과를 구체적으로 말씀해 주실 수 있나요?",
                "4명이 참여한 예약 웹 프로젝트에서 Spring Boot 기반 인증 API와 검색 쿼리 최적화를 맡았습니다. 복합 인덱스를 적용하고 테스트를 보강해 평균 응답 시간을 1.2초에서 0.25초로 줄였습니다."),
            new FrameworkQuestion(
                "it-ko-2", "IT", "ko-KR",
                "개발 중 예상치 못한 버그가 발생했을 때 원인을 어떻게 추적하고 해결했나요?",
                "Khi gặp lỗi ngoài dự kiến lúc phát triển, bạn đã truy tìm nguyên nhân và sửa như thế nào?",
                List.of("로그를 분석해 재현 조건을 찾았습니다", "근본 원인은 ~였습니다", "재발 방지를 위해 ~를 추가했습니다"),
                "수정 이후 같은 문제가 다시 생기지 않도록 어떤 테스트나 안전장치를 추가했나요?",
                "발표 이틀 전 동시 요청 시 응답이 멈추는 문제가 생겼습니다. 로그를 추적해 외부 HTTP 호출에 타임아웃이 없는 것을 확인했고, 타임아웃과 스트림 해제 로직을 추가한 뒤 50건 동시 테스트로 안정성을 검증했습니다."),
            new FrameworkQuestion(
                "it-ko-3", "IT", "ko-KR",
                "팀원과 기술 선택에 대해 의견이 달랐을 때 어떻게 조율했나요?",
                "Khi bất đồng với đồng đội về lựa chọn kỹ thuật, bạn đã điều phối thế nào?",
                List.of("장단점을 객관적 기준으로 비교했습니다", "간단한 프로토타입으로 검증했습니다", "팀 합의를 이끌어냈습니다"),
                "결정한 방식이 실제 개발 일정이나 유지보수에 어떤 결과를 가져왔나요?",
                "실시간 응답 방식으로 폴링과 SSE 중 의견이 갈렸을 때, 요청 수와 지연 시간을 간단한 테스트로 비교해 공유했습니다. 불필요한 요청이 70% 줄어드는 것을 확인하고 SSE로 합의해 일정 내에 마무리했습니다."),
            new FrameworkQuestion(
                "it-ko-4", "IT", "ko-KR",
                "요구사항이 명확하지 않은 기능을 맡았을 때 구현 전에 어떤 순서로 정리하나요?",
                "Khi nhận tính năng chưa rõ yêu cầu, bạn sắp xếp và làm rõ theo thứ tự nào trước khi code?",
                List.of("예외 상황과 불명확한 조건을 목록화합니다", "초안 설계로 먼저 확인받습니다", "작은 단위로 나누어 피드백을 받습니다"),
                "사전에 확인해서 재작업을 줄였던 구체적인 사례가 있나요?",
                "모호한 입력 조건과 오류 처리 기준을 먼저 정리하고 간단한 흐름도를 만들어 담당자와 확인합니다. 최소 범위를 먼저 합의한 뒤 단계적으로 구현해 불필요한 수정을 줄입니다.")));
  }

  private Map<String, List<FrameworkQuestion>> buildMarketingQuestions() {
    return Map.of(
        "vi-VN", List.of(
            new FrameworkQuestion(
                "mkt-vi-1", "MARKETING", "vi-VN",
                "Bạn hãy kể về một chiến dịch hoặc hoạt động truyền thông bạn từng tham gia và chỉ số kết quả bạn theo dõi.",
                "Kể về chiến dịch truyền thông bạn từng tham gia và chỉ số đo lường.",
                List.of("Mục tiêu & nhóm khách hàng hướng tới", "Phần việc bạn trực tiếp triển khai", "Con số tiếp cận, tương tác hoặc chuyển đổi"),
                "Trong chiến dịch đó, bạn đã thay đổi nội dung hay kênh nào khi thấy kết quả ban đầu chưa đạt kỳ vọng?",
                "Trong chiến dịch tuyển thành viên câu lạc bộ, tôi phụ trách nội dung bài viết và lịch đăng trên fanpage trong 2 tuần. Sau 4 ngày thấy tỷ lệ nhấp biểu mẫu thấp, tôi rút gọn tiêu đề và thêm câu chuyện thực tế của cựu thành viên, giúp lượt đăng ký tăng 45%."),
            new FrameworkQuestion(
                "mkt-vi-2", "MARKETING", "vi-VN",
                "Khi khách hàng chần chừ vì giá cao hơn đối thủ, bạn sẽ trao đổi thế nào để thuyết phục họ?",
                "Cách bạn xử lý từ chối khi khách hàng so sánh giá với đối thủ.",
                List.of("Lắng nghe nhu cầu ưu tiên của khách", "So sánh giá trị đi kèm thay vì giảm giá vội", "Đề xuất bước thử hoặc phương án phù hợp ngân sách"),
                "Nếu khách vẫn giữ ngân sách chặt, bạn sẽ đề xuất phương án thay thế nào mà không làm giảm uy tín dịch vụ?",
                "Tôi hỏi rõ tiêu chí khách quan tâm nhất là chi phí ban đầu hay hỗ trợ sau bán, sau đó chỉ ra phần bảo hành và thời gian triển khai giúp khách tiết kiệm chi phí vận hành. Nếu ngân sách vẫn giới hạn, tôi đề xuất gói cơ bản trước để khách kiểm chứng hiệu quả."),
            new FrameworkQuestion(
                "mkt-vi-3", "MARKETING", "vi-VN",
                "Nếu ngân sách quảng cáo bị cắt giảm một nửa ngay giữa tháng, bạn sẽ ưu tiên giữ lại hoạt động nào?",
                "Cách ưu tiên kênh và ngân sách khi bị cắt giảm đột ngột.",
                List.of("Rà soát dữ liệu chi phí trên mỗi chuyển đổi", "Tạm dừng nhóm kém hiệu quả", "Tận dụng nội dung tự nhiên và tệp khách cũ"),
                "Bạn sẽ dựa vào chỉ số cụ thể nào để quyết định dừng hay giữ một nhóm quảng cáo?",
                "Tôi kiểm tra chi phí trên mỗi khách hàng tiềm năng của từng nhóm quảng cáo, tắt ngay các nhóm chi phí cao nhưng chuyển đổi thấp và dồn ngân sách cho 2 nhóm hiệu quả nhất, đồng thời tăng bài viết chia sẻ giá trị trên kênh tự nhiên."),
            new FrameworkQuestion(
                "mkt-vi-4", "MARKETING", "vi-VN",
                "Kể về một ý tưởng nội dung hoặc bán hàng của bạn từng không đạt kết quả như mong đợi và bạn rút ra điều gì.",
                "Kể về một ý tưởng chưa đạt kết quả và bài học rút ra.",
                List.of("Giả định ban đầu là gì", "Dữ liệu thực tế cho thấy điều gì", "Cách điều chỉnh ở lần tiếp theo"),
                "Bài học đó đã giúp bạn cải thiện kết quả ở hoạt động kế tiếp ra sao?",
                "Tôi từng làm chuỗi bài giới thiệu tính năng khá dài nhưng tỷ lệ đọc hết dưới 15%. Xem lại dữ liệu, tôi nhận ra người đọc cần ví dụ giải quyết vấn đề ngay đoạn đầu. Ở đợt sau tôi đổi sang bài ngắn theo tình huống thật và tỷ lệ tương tác tăng gấp đôi.")),

        "en-US", List.of(
            new FrameworkQuestion(
                "mkt-en-1", "MARKETING", "en-US",
                "Tell me about a campaign or sales initiative you worked on and the metrics you used to judge success.",
                "Kể về một chiến dịch marketing hoặc kinh doanh bạn từng làm và chỉ số đánh giá hiệu quả.",
                List.of("The target audience was...", "I owned the messaging and...", "We tracked conversion rate and achieved..."),
                "Which metric surprised you most, and what adjustment did you make mid-campaign?",
                "For a two-week student event campaign, I wrote the social copy and managed the registration funnel. When form completion stalled at 12 percent, I simplified the landing copy and added a schedule preview, lifting registrations by 40 percent."),
            new FrameworkQuestion(
                "mkt-en-2", "MARKETING", "en-US",
                "How do you handle a prospect who says your product is more expensive than a competitor?",
                "Bạn xử lý thế nào khi khách hàng nói sản phẩm của bạn đắt hơn đối thủ?",
                List.of("First, I ask what matters most to them...", "I connect price to total value...", "I offer a clear comparison or pilot..."),
                "Can you give an example of a value point you would emphasize instead of immediately offering a discount?",
                "I ask which outcome matters most to their team, then compare total cost of ownership including onboarding and support rather than headline price alone. If budget is fixed, I propose starting with a focused scope so they can verify ROI first."),
            new FrameworkQuestion(
                "mkt-en-3", "MARKETING", "en-US",
                "If your monthly campaign budget were cut in half today, what would you pause and what would you protect?",
                "Nếu ngân sách tháng bị cắt một nửa hôm nay, bạn sẽ dừng phần nào và giữ phần nào?",
                List.of("I review cost per qualified lead...", "I pause low-intent channels...", "I double down on high-converting segments..."),
                "What specific data would you check before turning off a channel?",
                "I audit cost per qualified lead and conversion rate by channel, pause broad awareness ads with weak return, and focus remaining spend on high-intent search and retargeting alongside organic customer case studies."),
            new FrameworkQuestion(
                "mkt-en-4", "MARKETING", "en-US",
                "Describe a pitch or content piece that underperformed. What did you change afterward?",
                "Kể về một bài thuyết trình hoặc nội dung kém hiệu quả và cách bạn điều chỉnh sau đó.",
                List.of("My initial hypothesis was...", "The response showed...", "In the next iteration, I changed..."),
                "How did your revised approach perform compared to the first attempt?",
                "An early product post I wrote focused too much on features and received low click-through. After reviewing reader drop-off, I rewrote the next post around one concrete customer problem and clear numbers, which doubled click-through rate.")),

        "ja-JP", List.of(
            new FrameworkQuestion(
                "mkt-ja-1", "MARKETING", "ja-JP",
                "これまでに関わった広報や営業の取り組みと、重視した成果指標を教えてください。",
                "Hãy chia sẻ một hoạt động truyền thông hoặc kinh doanh bạn từng tham gia và chỉ số bạn theo dõi.",
                List.of("対象顧客は〜でした", "私は〜の企画と発信を担当しました", "結果として〜％伸びました"),
                "途中で数字が伸び悩んだ場面はありましたか？どのように改善しましたか？",
                "イベント集客のSNS運用を担当した際、申込率を指標にしました。初週の反応が低かったため、参加メリットを冒頭にまとめた投稿へ改善し、申込数を約4割増やしました。"),
            new FrameworkQuestion(
                "mkt-ja-2", "MARKETING", "ja-JP",
                "お客様から他社より価格が高いと指摘された場合、どのように対応しますか？",
                "Nếu khách hàng nhận xét giá cao hơn đối thủ, bạn sẽ phản hồi ra sao?",
                List.of("まずお客様の優先課題を伺います", "価格だけでなく導入後の価値を説明します", "段階的なプランを提案します"),
                "すぐに値引きをせず納得してもらうために、どのような質問をされますか？",
                "まずお客様が最も重視する導入目的を伺い、サポート体制や運用負荷の削減を含めた総合的な価値を丁寧にお伝えします。ご予算が限られる場合は、必要最小限の範囲から試せる案をご提案します。"),
            new FrameworkQuestion(
                "mkt-ja-3", "MARKETING", "ja-JP",
                "限られた予算で成果を出すために、どの施策を優先して選びますか？",
                "Với ngân sách hạn chế, bạn sẽ ưu tiên chọn hoạt động nào để đạt hiệu quả?",
                List.of("獲得単価と成約率を確認します", "効果の高いチャネルに集中します", "既存顧客の声を活かします"),
                "どの数値を見て施策を継続するか判断されますか？",
                "獲得単価と実際の成約率を確認し、反応の薄い広告を止めて成果の高い経路に予算を集中します。並行して既存の利用事例を分かりやすく発信し、自然流入も補います。"),
            new FrameworkQuestion(
                "mkt-ja-4", "MARKETING", "ja-JP",
                "期待した反応が得られなかった企画の経験と、次に活かした学びを教えてください。",
                "Kể về một kế hoạch chưa đạt phản hồi mong muốn và bài học áp dụng cho lần sau.",
                List.of("当初の仮説は〜でした", "データから〜と分かりました", "次回は〜を改善しました"),
                "その改善によって次回の反応はどのように変わりましたか？",
                "機能説明を中心に書いた記事は閲覧後の離脱が多くなりました。読者の課題から入る構成へ見直したところ、問い合わせページへの遷移率が大きく改善しました。")),

        "ko-KR", List.of(
            new FrameworkQuestion(
                "mkt-ko-1", "MARKETING", "ko-KR",
                "직접 참여한 마케팅이나 영업 활동과 성과를 판단한 기준을 말씀해 주세요.",
                "Hãy kể về hoạt động marketing hoặc bán hàng bạn từng tham gia và tiêu chí đánh giá kết quả.",
                List.of("목표 고객층은 ~였습니다", "저는 ~ 콘텐츠와 채널을 맡았습니다", "전환율이 ~% 개선되었습니다"),
                "진행 중에 기대보다 수치가 낮았을 때 어떤 부분을 수정하셨나요?",
                "교내 행사 홍보를 맡아 신청 전환율을 핵심 지표로 관리했습니다. 초반 클릭 대비 신청이 적어 제목과 일정 안내를 간결하게 바꿨고, 최종 신청 수를 40% 이상 늘렸습니다."),
            new FrameworkQuestion(
                "mkt-ko-2", "MARKETING", "ko-KR",
                "고객이 경쟁사보다 가격이 높다고 망설일 때 어떻게 설득하시겠어요?",
                "Khi khách hàng do dự vì giá cao hơn đối thủ, bạn sẽ thuyết phục thế nào?",
                List.of("먼저 고객의 핵심 요구를 확인합니다", "가격 대비 장기적 가치를 설명합니다", "단계적 도입 방안을 제안합니다"),
                "가격을 바로 낮추지 않고 신뢰를 얻기 위해 어떤 근거를 제시하시겠어요?",
                "먼저 고객이 가장 중요하게 보는 해결 과제를 여쭤본 뒤, 사후 지원과 시간 절감 효과를 포함한 전체 가치를 구체적으로 비교해 드립니다. 예산 제약이 크다면 핵심 기능부터 시작하는 안을 제안하겠습니다."),
            new FrameworkQuestion(
                "mkt-ko-3", "MARKETING", "ko-KR",
                "마케팅 예산이 갑자기 절반으로 줄어든다면 어떤 활동을 먼저 유지하시겠어요?",
                "Nếu ngân sách marketing bị cắt một nửa đột ngột, bạn sẽ giữ hoạt động nào trước?",
                List.of("전환당 비용 데이터를 점검합니다", "효율이 낮은 집행을 중단합니다", "성과가 검증된 채널에 집중합니다"),
                "어떤 지표를 기준으로 유지와 중단을 결정하시겠어요?",
                "채널별 전환당 비용과 실제 문의율을 점검해 효율이 낮은 광고를 즉시 중단하고, 전환이 검증된 채널과 기존 고객 사례 콘텐츠에 집중하겠습니다."),
            new FrameworkQuestion(
                "mkt-ko-4", "MARKETING", "ko-KR",
                "기대만큼 성과가 나오지 않았던 기획 경험과 거기서 얻은 개선점을 말씀해 주세요.",
                "Kể về một kế hoạch không đạt kỳ vọng và điểm bạn cải thiện sau đó.",
                List.of("처음 가설은 ~였습니다", "반응 데이터를 보니...", "다음에는 ~로 바꾸어 개선했습니다"),
                "개선한 방식은 다음 활동에서 어떤 결과로 이어졌나요?",
                "기능 소개 위주로 작성한 홍보 글의 반응이 낮았습니다. 독자가 겪는 문제 상황을 첫 문장에 배치하는 방식으로 바꾼 뒤 클릭률이 두 배 가까이 올랐습니다.")));
  }

  private Map<String, List<FrameworkQuestion>> buildAdminCsQuestions() {
    return Map.of(
        "vi-VN", List.of(
            new FrameworkQuestion(
                "cs-vi-1", "ADMIN_CS", "vi-VN",
                "Khi khách hàng đang bức xúc vì đơn hàng hoặc dịch vụ bị trễ, bạn sẽ mở lời và xử lý theo trình tự nào?",
                "Trình tự bạn xử lý khi khách hàng bức xúc vì dịch vụ chậm trễ.",
                List.of("Lắng nghe và xin lỗi rõ nguyên nhân", "Kiểm tra ngay tình trạng thực tế", "Chốt mốc xử lý cụ thể và theo dõi lại"),
                "Nếu bạn chưa thể giải quyết ngay trong cuộc gọi đó, bạn sẽ hẹn phản hồi lại khách hàng như thế nào?",
                "Tôi lắng nghe khách trình bày hết mà không ngắt lời, xin lỗi ngắn gọn về sự chậm trễ, kiểm tra ngay mã hồ sơ để nói rõ nguyên nhân và cam kết khung giờ cập nhật tiếp theo cho khách."),
            new FrameworkQuestion(
                "cs-vi-2", "ADMIN_CS", "vi-VN",
                "Khi cùng lúc có nhiều yêu cầu từ các phòng ban khác nhau và đều báo gấp, bạn sắp xếp thứ tự xử lý ra sao?",
                "Cách bạn sắp xếp ưu tiên khi nhận nhiều việc gấp cùng lúc.",
                List.of("Hỏi rõ hạn chót thực tế và mức độ ảnh hưởng", "Tách việc xử lý nhanh và việc cần phối hợp", "Thông báo rõ lịch bàn giao cho từng bên"),
                "Bạn đã từng phải thương lượng lùi hạn một đầu việc chưa? Bạn nói thế nào để bên kia đồng ý?",
                "Tôi xác nhận hạn chót thật và mức ảnh hưởng của từng yêu cầu, ưu tiên việc ảnh hưởng trực tiếp tới khách hàng hoặc tiến độ chung, rồi báo rõ thời gian hoàn thành dự kiến cho các bộ phận còn lại."),
            new FrameworkQuestion(
                "cs-vi-3", "ADMIN_CS", "vi-VN",
                "Kể về một lần bạn phát hiện sai sót nhỏ trong hồ sơ hoặc quy trình làm việc và cách bạn khắc phục.",
                "Kể về lần bạn phát hiện lỗi trong hồ sơ/quy trình và cách khắc phục.",
                List.of("Sai sót nằm ở bước nào", "Cách xử lý ngay để không ảnh hưởng khách", "Tạo checklist phòng lặp lại"),
                "Sau sự việc đó, nhóm bạn có giữ lại thói quen kiểm tra nào giúp giảm lỗi không?",
                "Khi kiểm tra danh sách đăng ký sự kiện, tôi phát hiện 12 email bị lệch cột do gộp bảng. Tôi đối chiếu lại dữ liệu gốc, gửi xác nhận kịp trước giờ mở cửa và lập mẫu kiểm tra cột cố định cho các đợt sau."),
            new FrameworkQuestion(
                "cs-vi-4", "ADMIN_CS", "vi-VN",
                "Khi khách hàng yêu cầu một ngoại lệ nằm ngoài chính sách công ty, bạn từ chối thế nào để vẫn giữ thiện cảm?",
                "Cách từ chối yêu cầu ngoài chính sách mà vẫn giữ trải nghiệm tốt.",
                List.of("Ghi nhận mong muốn của khách", "Giải thích ngắn lý do chính sách", "Đề xuất phương án hỗ trợ trong phạm vi cho phép"),
                "Nếu khách vẫn không hài lòng với phương án thay thế, bước tiếp theo bạn sẽ làm gì?",
                "Tôi ghi nhận nhu cầu của khách, giải thích ngắn gọn giới hạn chính sách bằng giọng điềm tĩnh và đưa ra ngay phương án hỗ trợ gần nhất trong thẩm quyền, tránh nói cộc lốc rằng công ty không hỗ trợ.")),

        "en-US", List.of(
            new FrameworkQuestion(
                "cs-en-1", "ADMIN_CS", "en-US",
                "When an upset customer calls about a delayed service, what steps do you take first?",
                "Khi khách hàng bức xúc gọi về dịch vụ bị trễ, bạn làm những bước nào trước tiên?",
                List.of("I listen without interrupting and apologize...", "I verify the current status...", "I give a concrete follow-up time..."),
                "What if the issue depends on another team and you cannot fix it during that first call?",
                "I listen calmly, acknowledge the inconvenience, check the exact order status, and give a realistic timeframe for resolution. If another team must act, I set a specific follow-up time and update the customer before that deadline."),
            new FrameworkQuestion(
                "cs-en-2", "ADMIN_CS", "en-US",
                "How do you prioritize when three departments send you urgent requests at the same time?",
                "Bạn sắp xếp ưu tiên ra sao khi ba phòng ban gửi yêu cầu gấp cùng lúc?",
                List.of("I clarify true deadlines and impact...", "I communicate realistic delivery times...", "I batch quick tasks efficiently..."),
                "Can you share a concrete example of how you communicated a revised deadline without causing friction?",
                "I check the real deadline and customer impact of each request, handle time-critical items first, and promptly tell each requester when they can expect delivery so no one is left guessing."),
            new FrameworkQuestion(
                "cs-en-3", "ADMIN_CS", "en-US",
                "Tell me about a time you caught a documentation or process error before it caused a bigger issue.",
                "Kể về một lần bạn phát hiện lỗi hồ sơ hoặc quy trình trước khi nó gây hậu quả lớn.",
                List.of("While reviewing records, I noticed...", "I corrected the data by...", "I added a checklist to prevent..."),
                "What concrete habit or template did you introduce afterward?",
                "While preparing an event guest list, I noticed misaligned email columns affecting 12 attendees. I cross-checked the source form, corrected the records before invitations went out, and added a quick validation step to our sheet."),
            new FrameworkQuestion(
                "cs-en-4", "ADMIN_CS", "en-US",
                "How do you say no to a customer request that falls outside company policy while keeping trust?",
                "Bạn từ chối yêu cầu ngoài chính sách công ty thế nào mà vẫn giữ được thiện cảm?",
                List.of("I acknowledge their situation...", "I explain the policy clearly without jargon...", "I offer the closest alternative..."),
                "How do you keep the conversation calm if the customer pushes back a second time?",
                "I acknowledge why the request matters to them, state the policy boundary clearly without sounding defensive, and immediately offer the best available alternative within policy.")),

        "ja-JP", List.of(
            new FrameworkQuestion(
                "cs-ja-1", "ADMIN_CS", "ja-JP",
                "納品や対応の遅れでお客様がお怒りの場合、最初にどのような手順で対応しますか？",
                "Khi khách hàng bức xúc vì giao hàng hoặc xử lý chậm, bạn xử lý theo trình tự nào trước?",
                List.of("まずお話を遮らずに伺いお詫びします", "現在の状況を正確に確認します", "次の連絡時刻を明確にお伝えします"),
                "その場で解決できない場合、どのような伝え方でお客様の不安を減らしますか？",
                "まずお話を遮らずにお詫びし、状況を確認したうえで原因と今後の対応予定をお伝えします。すぐに解決できない場合も、必ず次回のご連絡時刻を約束し期限前にお知らせします。"),
            new FrameworkQuestion(
                "cs-ja-2", "ADMIN_CS", "ja-JP",
                "複数の部署から同時に急ぎの依頼が来た場合、どのように優先順位をつけますか？",
                "Khi nhiều bộ phận gửi yêu cầu gấp cùng lúc, bạn đặt thứ tự ưu tiên ra sao?",
                List.of("本来の締切と影響範囲を確認します", "着手順と完了予定を早めに共有します", "漏れがないよう一覧で管理します"),
                "納期調整をお願いする際、どのような点に気を付けていますか？",
                "それぞれの締切と業務への影響度を確認し、影響が大きい依頼から着手します。ほかの担当者にも完了予定時刻を早めに共有し、安心して待っていただけるようにします。"),
            new FrameworkQuestion(
                "cs-ja-3", "ADMIN_CS", "ja-JP",
                "書類や手順の小さなミスに気付いて防いだ経験があれば教えてください。",
                "Kể về một lần bạn phát hiện lỗi nhỏ trong tài liệu hoặc quy trình và xử lý kịp thời.",
                List.of("確認作業中に〜の誤りに気付きました", "元データと照合して修正しました", "チェックリストを作成しました"),
                "その後、同じミスを防ぐためにどのような工夫を続けましたか？",
                "案内メールの送付前に宛先リストを確認した際、氏名のずれに気付きました。元データと照合して修正したうえで、送付前の確認項目を短いチェック表にまとめました。"),
            new FrameworkQuestion(
                "cs-ja-4", "ADMIN_CS", "ja-JP",
                "規定外の要望をお客様からいただいた際、どのように丁寧にお断りしますか？",
                "Khi khách hàng yêu cầu ngoài quy định, bạn từ chối khéo léo thế nào?",
                List.of("ご事情への理解を示します", "規定の理由を簡潔にお伝えします", "代替案をご提案します"),
                "代替案でもご納得いただけない場合、次にどのような対応を取りますか？",
                "まずご要望の背景を受け止め、対応できない理由を簡潔にお伝えしたうえで、規定内でできる最善の代替案をご提案します。")),

        "ko-KR", List.of(
            new FrameworkQuestion(
                "cs-ko-1", "ADMIN_CS", "ko-KR",
                "서비스 지연으로 화가 난 고객을 응대할 때 어떤 순서로 문제를 해결하시겠어요?",
                "Khi tiếp nhận khách hàng bức xúc vì dịch vụ chậm trễ, bạn xử lý theo thứ tự nào?",
                List.of("먼저 말씀을 끝까지 듣고 사과드립니다", "정확한 진행 상태를 확인합니다", "후속 안내 시점을 명확히 약속합니다"),
                "첫 통화에서 바로 해결이 어려운 상황이라면 고객에게 어떻게 안내하시겠어요?",
                "먼저 고객의 불편을 끝까지 듣고 진심으로 사과드린 뒤, 현재 처리 상태를 정확히 확인해 안내합니다. 바로 해결이 어렵다면 다음 연락 시간을 분명히 약속하고 시간 전에 먼저 연락드립니다."),
            new FrameworkQuestion(
                "cs-ko-2", "ADMIN_CS", "ko-KR",
                "여러 부서에서 동시에 긴급 요청이 들어올 때 우선순위를 어떻게 정하시나요?",
                "Khi nhiều phòng ban gửi yêu cầu khẩn cùng lúc, bạn sắp xếp ưu tiên thế nào?",
                List.of("실제 마감과 영향도를 확인합니다", "예상 완료 시간을 먼저 공유합니다", "누락 없이 체크리스트로 관리합니다"),
                "일정 조율이 필요할 때 상대 부서와 어떻게 소통하시나요?",
                "각 요청의 실제 마감 시간과 고객 영향도를 먼저 확인해 우선순위를 정하고, 나머지 부서에도 예상 전달 시점을 바로 공유해 혼선을 줄입니다."),
            new FrameworkQuestion(
                "cs-ko-3", "ADMIN_CS", "ko-KR",
                "문서나 업무 절차에서 작은 오류를 미리 발견해 바로잡았던 경험을 말씀해 주세요.",
                "Hãy kể một lần bạn phát hiện và sửa kịp sai sót nhỏ trong hồ sơ hoặc quy trình.",
                List.of("검토 과정에서 ~ 오류를 발견했습니다", "원본 자료와 대조해 수정했습니다", "재발 방지 점검표를 만들었습니다"),
                "그 경험 이후 업무 정확도를 높이기 위해 유지하고 있는 습관이 있나요?",
                "행사 안내 명단을 점검하다 이메일 열이 밀린 오류를 발견했습니다. 원본 설문과 대조해 발송 전에 수정했고, 이후에는 발송 전 3단계 확인표를 만들어 활용했습니다."),
            new FrameworkQuestion(
                "cs-ko-4", "ADMIN_CS", "ko-KR",
                "회사 정책상 수용하기 어려운 고객 요청을 어떻게 정중히 거절하시겠어요?",
                "Bạn từ chối khéo léo thế nào với yêu cầu khách hàng nằm ngoài chính sách?",
                List.of("고객 상황에 공감합니다", "정책 기준을 간결하게 설명합니다", "가능한 대안을 함께 제시합니다"),
                "고객이 대안에도 만족하지 못할 경우 다음 단계로 어떻게 대응하시겠어요?",
                "먼저 고객의 입장에 공감한 뒤 정책상 어려운 이유를 차분하게 설명하고, 정책 범위 내에서 도울 수 있는 가장 가까운 대안을 함께 제시하겠습니다.")));
  }

  private Map<String, List<FrameworkQuestion>> buildGeneralQuestions() {
    return Map.of(
        "vi-VN", List.of(
            new FrameworkQuestion(
                "gen-vi-1", "GENERAL", "vi-VN",
                "Bạn hãy giới thiệu ngắn gọn về bản thân và điểm phù hợp nhất của bạn với vị trí đang ứng tuyển.",
                "Giới thiệu ngắn gọn về bản thân và điểm phù hợp với vị trí ứng tuyển.",
                List.of("Nền tảng học tập hoặc kinh nghiệm gần nhất", "1 kỹ năng nổi bật kèm ví dụ ngắn", "Lý do chọn vị trí này"),
                "Bạn có thể nêu một kết quả cụ thể chứng minh điểm mạnh bạn vừa nhắc tới không?",
                "Tôi vừa hoàn thành năm cuối ngành công nghệ thông tin và có 6 tháng thực tập hỗ trợ vận hành sản phẩm. Điểm mạnh của tôi là nắm bắt quy trình nhanh và phối hợp nhóm rõ ràng, từng giúp rút ngắn thời gian tổng hợp báo cáo tuần từ 3 giờ xuống 45 phút."),
            new FrameworkQuestion(
                "gen-vi-2", "GENERAL", "vi-VN",
                "Kể về một lần dự án hoặc công việc nhóm bị chậm tiến độ và bạn đã làm gì để đưa kế hoạch về đúng hạn.",
                "Kể về lần nhóm bị chậm tiến độ và hành động cụ thể của bạn.",
                List.of("Bối cảnh trễ hạn (Situation)", "Nhiệm vụ của riêng bạn (Task)", "Hành động cụ thể & kết quả (Action + Result)"),
                "Trong tình huống đó, hành động nào là do chính bạn chủ động đề xuất và kết quả đo được ra sao?",
                "Trước hạn nộp 4 ngày, nhóm tôi còn tồn 3 đầu việc do phân công trùng lặp. Tôi chủ động rà lại tiêu chí chính, cắt phần phụ, chia lại đầu việc theo ngày và cập nhật nhanh 10 phút mỗi tối. Nhóm hoàn thành sớm 6 tiếng và đạt 8,8/10."),
            new FrameworkQuestion(
                "gen-vi-3", "GENERAL", "vi-VN",
                "Khi nhận góp ý thẳng thắn rằng một phần công việc của bạn chưa đạt yêu cầu, bạn phản ứng thế nào?",
                "Cách bạn tiếp nhận phản hồi phê bình và cải thiện công việc.",
                List.of("Lắng nghe để hiểu đúng tiêu chí thiếu", "Chỉnh sửa và kiểm tra lại cụ thể", "Kết quả cải thiện sau đó"),
                "Bạn có thể kể một ví dụ thực tế bạn từng sửa theo góp ý và thấy kết quả tốt hơn không?",
                "Khi người hướng dẫn góp ý báo cáo của tôi thiếu số liệu so sánh, tôi hỏi rõ những chỉ số cần bổ sung, đối chiếu lại dữ liệu trong ngày và gửi bản chỉnh sửa kèm tóm tắt thay đổi. Từ đó các báo cáo sau đều được duyệt ngay lần đầu."),
            new FrameworkQuestion(
                "gen-vi-4", "GENERAL", "vi-VN",
                "Trong 3 đến 6 tháng đầu nếu nhận việc, bạn đặt mục tiêu ưu tiên hoàn thành điều gì trước?",
                "Mục tiêu ưu tiên của bạn trong 3 đến 6 tháng đầu làm việc.",
                List.of("Nắm quy trình và tiêu chuẩn nhóm trong tháng đầu", "Đảm nhận độc lập đầu việc chính", "Tạo ra cải tiến nhỏ đo được"),
                "Bạn sẽ tự đánh giá tiến độ của mình sau 2 tháng đầu dựa trên dấu hiệu nào?",
                "Tháng đầu tôi tập trung nắm quy trình, tài liệu và hoàn thành tốt các đầu việc được giao. Từ tháng thứ hai, tôi đặt mục tiêu tự xử lý ổn định các tác vụ thường ngày và chủ động đề xuất tối ưu cho một khâu lặp lại.")),

        "en-US", List.of(
            new FrameworkQuestion(
                "gen-en-1", "GENERAL", "en-US",
                "Please introduce yourself briefly and highlight one strength relevant to this role.",
                "Hãy giới thiệu ngắn gọn về bản thân và nêu một điểm mạnh phù hợp với vị trí này.",
                List.of("My background is in...", "One strength I bring is...", "For example, I recently..."),
                "Could you share one concrete result that demonstrates that strength?",
                "I am a final-year student with six months of internship experience supporting product operations. My main strength is structured execution: I automated a weekly tracking sheet that cut reporting time from three hours to 45 minutes."),
            new FrameworkQuestion(
                "gen-en-2", "GENERAL", "en-US",
                "Tell me about a time a group project fell behind schedule and what you did to recover.",
                "Kể về một lần dự án nhóm bị chậm tiến độ và cách bạn kéo lại đúng hạn.",
                List.of("Four days before the deadline...", "My role was to...", "I reorganized the tasks and delivered..."),
                "What specific step did you personally take, and what was the final outcome?",
                "Four days before submission, our four-person team fell behind due to overlapping tasks. I reviewed grading priorities, trimmed one optional feature, set daily checkpoints, and delivered the completed project six hours early."),
            new FrameworkQuestion(
                "gen-en-3", "GENERAL", "en-US",
                "Describe a time you received critical feedback on your work. How did you respond?",
                "Kể về một lần bạn nhận góp ý thẳng thắn về công việc và cách bạn phản hồi.",
                List.of("My mentor pointed out that...", "I asked clarifying questions...", "On the next task, I improved..."),
                "What concrete change did you make after receiving that feedback?",
                "My supervisor noted my weekly summary lacked clear numbers. I asked which metrics mattered most, added a concise comparison table the same afternoon, and subsequent reports were approved without revisions."),
            new FrameworkQuestion(
                "gen-en-4", "GENERAL", "en-US",
                "What would be your top priority during your first 90 days in this role?",
                "Ưu tiên hàng đầu của bạn trong 90 ngày đầu làm việc ở vị trí này là gì?",
                List.of("In the first month, I will learn...", "By month two, I aim to own...", "I will measure progress by..."),
                "How would you check whether you are meeting expectations after the first month?",
                "In the first month I would focus on learning team workflows and quality standards. By the third month I aim to handle core deliverables independently and suggest one measurable workflow improvement.")),

        "ja-JP", List.of(
            new FrameworkQuestion(
                "gen-ja-1", "GENERAL", "ja-JP",
                "簡単に自己紹介と、このポジションに活かせる強みを1つ教えてください。",
                "Hãy giới thiệu ngắn gọn về bản thân và 1 điểm mạnh phù hợp với vị trí này.",
                List.of("私は〜を専攻・経験しています", "強みは〜です", "具体的には〜の成果を出しました"),
                "その強みが実際に役立った具体的な場面を1つ教えていただけますか？",
                "大学で情報系を専攻し、半年間インターンで業務改善に携わりました。強みは課題を整理して実行する力で、週次集計の手順を見直し作業時間を3時間から45分に短縮しました。"),
            new FrameworkQuestion(
                "gen-ja-2", "GENERAL", "ja-JP",
                "チーム活動で予定が遅れた際、どのように立て直したか教えてください。",
                "Kể về một lần hoạt động nhóm bị chậm tiến độ và cách bạn đưa lại đúng kế hoạch.",
                List.of("締切直前に〜という課題がありました", "私は〜を担当しました", "優先順位を見直し期限内に完了しました"),
                "その中であなた自身が主体的に行った行動と最終結果を教えてください。",
                "提出4日前に作業の重複で遅れが出た際、必須要件を整理して優先度の低い機能を削り、毎日10分の進捗確認を提案しました。結果として締切6時間前に提出を完了できました。"),
            new FrameworkQuestion(
                "gen-ja-3", "GENERAL", "ja-JP",
                "自分の成果物に対して厳しい指摘を受けたとき、どのように対応しましたか？",
                "Khi nhận góp ý nghiêm khắc về kết quả công việc, bạn đã xử lý ra sao?",
                List.of("指摘の意図を確認しました", "当日中に改善案を反映しました", "次回以降に活かしました"),
                "その指摘を受けたあと、具体的にどのような改善につながりましたか？",
                "報告資料に数値根拠が不足していると指摘を受けた際、必要な指標を確認してその日のうちに比較表を追加しました。以降は初回確認で承認されるようになりました。"),
            new FrameworkQuestion(
                "gen-ja-4", "GENERAL", "ja-JP",
                "入社・参加後の最初の3か月間で、特に意識して取り組みたいことは何ですか？",
                "Trong 3 tháng đầu sau khi tham gia, bạn muốn tập trung làm tốt điều gì nhất?",
                List.of("最初の1か月で業務手順を習得します", "2か月目以降は主体的に担当します", "振り返りを通じて改善します"),
                "1か月目の終わりに、どのような状態になっていたいですか？",
                "最初の1か月でチームの進め方と品質基準を正確に理解し、3か月目までには定常業務を安定して一人で完結できる状態を目指します。")),

        "ko-KR", List.of(
            new FrameworkQuestion(
                "gen-ko-1", "GENERAL", "ko-KR",
                "간단히 자기소개와 이 직무에 가장 잘 맞는 본인의 강점 한 가지를 말씀해 주세요.",
                "Hãy giới thiệu ngắn gọn bản thân và 1 điểm mạnh phù hợp nhất với vị trí này.",
                List.of("저는 ~을 전공/경험했습니다", "가장 큰 강점은 ~입니다", "실제로 ~ 성과를 냈습니다"),
                "그 강점이 실제 결과로 이어졌던 구체적인 사례를 한 가지 더 들려주시겠어요?",
                "정보공학을 전공하며 6개월간 인턴으로 운영 업무를 지원했습니다. 제 강점은 문제를 구조화해 실행하는 능력이며, 주간 보고 양식을 자동화해 작성 시간을 3시간에서 45분으로 줄였습니다."),
            new FrameworkQuestion(
                "gen-ko-2", "GENERAL", "ko-KR",
                "팀 프로젝트 일정이 밀렸을 때 본인이 어떻게 대처했는지 경험을 말씀해 주세요.",
                "Hãy kể kinh nghiệm xử lý khi dự án nhóm bị chậm tiến độ.",
                List.of("마감 4일 전 ~ 문제가 생겼습니다", "제 역할은 ~였습니다", "우선순위를 조정해 제시간에 마쳤습니다"),
                "그 상황에서 본인이 직접 주도한 행동과 최종 결과는 무엇이었나요?",
                "마감 4일 전 업무 중복으로 일정이 지연되었을 때 핵심 평가 기준을 다시 정리하고 부가 기능을 줄여 일별 체크를 진행했습니다. 덕분에 마감 6시간 전에 안정적으로 제출했습니다."),
            new FrameworkQuestion(
                "gen-ko-3", "GENERAL", "ko-KR",
                "본인의 결과물에 대해 냉정한 피드백을 받았을 때 어떻게 대응했나요?",
                "Khi nhận phản hồi thẳng thắn về kết quả công việc, bạn đã phản ứng thế nào?",
                List.of("부족한 기준을 먼저 확인했습니다", "바로 보완해 다시 공유했습니다", "이후 업무에 적용했습니다"),
                "그 피드백을 반영한 뒤 실제로 어떤 변화가 있었나요?",
                "보고서에 수치 근거가 부족하다는 피드백을 받았을 때 필요한 지표를 확인해 당일 비교표를 보완했습니다. 그 이후 작성한 보고서는 별도 수정 없이 바로 승인되었습니다."),
            new FrameworkQuestion(
                "gen-ko-4", "GENERAL", "ko-KR",
                "합류 후 처음 3개월 동안 가장 우선순위를 두고 이루고 싶은 목표는 무엇인가요?",
                "Trong 3 tháng đầu sau khi gia nhập, mục tiêu ưu tiên nhất của bạn là gì?",
                List.of("첫 달에는 업무 기준을 익히겠습니다", "둘째 달부터는 주도적으로 수행하겠습니다", "작은 개선 결과를 만들겠습니다"),
                "첫 달이 끝났을 때 스스로 잘 적응했다고 판단할 기준은 무엇인가요?",
                "첫 달에는 팀의 업무 방식과 기준을 정확히 익히고, 3개월 안에 핵심 실무를 안정적으로 독립 수행하며 반복 업무 한 가지를 효율화하는 것을 목표로 삼겠습니다.")));
  }
}
