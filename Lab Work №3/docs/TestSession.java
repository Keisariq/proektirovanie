package ru.district.testing.delivery.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Агрегат «сессия тестирования». Здесь сосредоточены правила отправки теста. */
public final class TestSession {
    /** Допуск на задержку сети после окончания времени теста. */
    static final Duration GRACE = Duration.ofSeconds(30);

    private final String id;
    private final String testId;
    private final String studentId;
    private final Instant startedAt;
    private final Map<String, Answer> drafts = new LinkedHashMap<>();
    private SessionStatus status;

    public TestSession(String id, String testId, String studentId, Instant startedAt,
                       SessionStatus status, List<Answer> drafts) {
        this.id = id;
        this.testId = testId;
        this.studentId = studentId;
        this.startedAt = startedAt;
        this.status = status;
        drafts.forEach(a -> this.drafts.put(a.questionId(), a));
    }

    public Submission submit(List<Answer> sent, TestDefinition definition, AnswerValidation validation,
                             Instant now, String submissionId) {
        if (status != SessionStatus.IN_PROGRESS) {
            throw new SubmissionRejectedException(RejectionReason.ALREADY_SUBMITTED,
                    "Сессия " + id + " уже отправлена");
        }
        boolean timedOut = now.isAfter(startedAt.plus(definition.timeLimit()).plus(GRACE));

        Map<String, Answer> effective = new LinkedHashMap<>(drafts);
        if (!timedOut) {
            sent.forEach(a -> effective.put(a.questionId(), a));
        }
        effective.values().removeIf(Answer::isBlank);

        boolean manual = false;
        for (Answer answer : effective.values()) {
            Question question = definition.question(answer.questionId()).orElseThrow(() ->
                    new SubmissionRejectedException(RejectionReason.UNKNOWN_QUESTION,
                            "Вопрос " + answer.questionId() + " не входит в тест " + testId));
            validation.validate(question, answer);
            manual |= question.type().requiresManualGrading();
        }

        status = SessionStatus.SUBMITTED;   // меняем состояние только после успешной проверки
        drafts.clear();
        return new Submission(submissionId, id, testId, studentId,
                List.copyOf(effective.values()), now, timedOut, manual);
    }

    public String id() { return id; }
    public String testId() { return testId; }
    public String studentId() { return studentId; }
    public SessionStatus status() { return status; }
    public Map<String, Answer> drafts() { return Collections.unmodifiableMap(drafts); }
}
