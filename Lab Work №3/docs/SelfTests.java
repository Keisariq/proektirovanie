package ru.district.testing.delivery;

import ru.district.testing.delivery.api.ApiResponse;
import ru.district.testing.delivery.api.SubmitRequest;
import ru.district.testing.delivery.api.TestSessionController;
import ru.district.testing.delivery.application.SubmissionEventPublisher;
import ru.district.testing.delivery.application.SubmissionService;
import ru.district.testing.delivery.application.TestSubmittedEvent;
import ru.district.testing.delivery.domain.*;
import ru.district.testing.delivery.infrastructure.*;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** Тесты без внешних библиотек: запуск через scripts/run-tests.sh. */
public final class SelfTests {
    private static final Instant START = Instant.parse("2026-12-10T09:00:00Z");
    private static int passed;

    static final class Fixture {
        final InMemoryAnswerDraftRepository sessions = new InMemoryAnswerDraftRepository();
        final InMemorySubmissionRepository submissions;
        final List<TestSubmittedEvent> events = new ArrayList<>();
        final TestSessionController controller;

        Fixture(Instant now, SubmissionRepository repo, InMemorySubmissionRepository inspected) {
            this.submissions = inspected;
            TestDefinition test = new TestDefinition("T", Duration.ofMinutes(45), Map.of(
                    "Q1", new Question("Q1", QuestionType.MULTIPLE_CHOICE),
                    "Q2", new Question("Q2", QuestionType.MULTIPLE_CHOICE),
                    "Q3", new Question("Q3", QuestionType.SHORT_TEXT),
                    "Q4", new Question("Q4", QuestionType.ESSAY)));
            sessions.save(new TestSession("S", "T", "stu", START, SessionStatus.IN_PROGRESS,
                    List.of(new Answer("Q1", "A"))));
            AtomicInteger counter = new AtomicInteger();
            SubmissionEventPublisher publisher = events::add;
            SubmissionService service = new SubmissionService(sessions, sessions,
                    new InMemoryTestDefinitionRepository(Map.of("T", test)), repo, publisher,
                    validation(), Clock.fixed(now, ZoneOffset.UTC), () -> "SUB-" + counter.incrementAndGet());
            controller = new TestSessionController(
                    new CenterDeviceValidator(new InMemoryRegisteredDeviceRepository(Set.of("PC-1"))), service);
        }

        Fixture(Instant now) { this(now, new InMemorySubmissionRepository()); }

        private Fixture(Instant now, InMemorySubmissionRepository repo) { this(now, repo, repo); }

        Fixture(Instant now, SubmissionRepository repo) { this(now, repo, new InMemorySubmissionRepository()); }
    }

    static AnswerValidation validation() {
        return new AnswerValidation(List.of(new ChoiceAnswerValidator(),
                new TextLengthValidator(QuestionType.SHORT_TEXT, 500),
                new TextLengthValidator(QuestionType.ESSAY, 20_000)));
    }

    static Fixture at(String time) {
        return new Fixture(Instant.parse("2026-12-10T" + time + "Z"));
    }

    public static void main(String[] args) {
        happyPathMergesDraftsAndRequest();
        requestOverridesDraft();
        blankAnswersAreSkipped();
        graceWindowAccepted();
        timeoutUsesDraftsOnly();
        secondSubmitIsConflict();
        unknownDeviceIs403();
        unknownSessionIs404();
        unknownQuestionIs422AndSessionStaysOpen();
        invalidAnswersAre422();
        validatorsHonorContract();
        decoratedRepositoryIsSubstitutable();
        System.out.println("Все тесты пройдены: " + passed);
    }

    static SubmitRequest req(Answer... answers) {
        return new SubmitRequest("S", "PC-1", List.of(answers));
    }

    static void happyPathMergesDraftsAndRequest() {
        Fixture f = at("09:40:00");
        ApiResponse r = f.controller.submit(req(new Answer("Q3", "текст"), new Answer("Q4", "эссе")));
        check(r.status() == 201, "201 при успехе");
        check(f.submissions.all().get(0).answers().size() == 3, "черновик Q1 + два ответа из запроса");
        check(f.events.size() == 1 && f.events.get(0).manualGradingRequired(), "одно событие, нужна ручная проверка");
    }

    static void requestOverridesDraft() {
        Fixture f = at("09:40:00");
        f.controller.submit(req(new Answer("Q1", "B")));
        Answer q1 = f.submissions.all().get(0).answers().get(0);
        check(q1.value().equals("B"), "ответ из запроса важнее черновика");
        check(!f.events.get(0).manualGradingRequired(), "только тестовые вопросы: ручная проверка не нужна");
    }

    static void blankAnswersAreSkipped() {
        Fixture f = at("09:40:00");
        f.controller.submit(req(new Answer("Q2", "  "), new Answer("Q3", "")));
        check(f.submissions.all().get(0).answers().size() == 1, "пустые ответы не сохраняются");
    }

    static void graceWindowAccepted() {
        Fixture f = at("09:45:20");
        f.controller.submit(req(new Answer("Q2", "B")));
        check(!f.submissions.all().get(0).timedOut(), "в пределах 30 с допуска: не timedOut");
    }

    static void timeoutUsesDraftsOnly() {
        Fixture f = at("09:46:00");
        ApiResponse r = f.controller.submit(req(new Answer("Q2", "B")));
        check(r.status() == 201, "после таймаута отправка принимается");
        Submission s = f.submissions.all().get(0);
        check(s.timedOut() && s.answers().size() == 1, "ответы запроса игнорируются, берутся черновики");
    }

    static void secondSubmitIsConflict() {
        Fixture f = at("09:40:00");
        f.controller.submit(req(new Answer("Q2", "B")));
        ApiResponse r = f.controller.submit(req(new Answer("Q2", "C")));
        check(r.status() == 409, "повторная отправка: 409");
        check(f.events.size() == 1, "событие не дублируется");
    }

    static void unknownDeviceIs403() {
        Fixture f = at("09:40:00");
        ApiResponse r = f.controller.submit(new SubmitRequest("S", "HOME", List.of()));
        check(r.status() == 403 && f.events.isEmpty() && f.submissions.all().isEmpty(), "403, ничего не сохранено");
    }

    static void unknownSessionIs404() {
        Fixture f = at("09:40:00");
        check(f.controller.submit(new SubmitRequest("X", "PC-1", List.of())).status() == 404, "404");
    }

    static void unknownQuestionIs422AndSessionStaysOpen() {
        Fixture f = at("09:40:00");
        ApiResponse r = f.controller.submit(req(new Answer("Q99", "A")));
        check(r.status() == 422, "422 на чужой вопрос");
        check(f.sessions.findSession("S").orElseThrow().status() == SessionStatus.IN_PROGRESS, "сессия осталась открытой");
        check(f.events.isEmpty() && f.submissions.all().isEmpty(), "ничего не сохранено и не опубликовано");
        check(f.controller.submit(req(new Answer("Q2", "B"))).status() == 201, "после ошибки можно отправить заново");
    }

    static void invalidAnswersAre422() {
        Fixture f = at("09:40:00");
        check(f.controller.submit(req(new Answer("Q2", "AB"))).status() == 422, "два варианта сразу: 422");
        check(f.controller.submit(req(new Answer("Q4", "x".repeat(20_001)))).status() == 422, "слишком длинное эссе: 422");
    }

    static void validatorsHonorContract() {
        List<AnswerValidator> all = List.of(new ChoiceAnswerValidator(),
                new TextLengthValidator(QuestionType.SHORT_TEXT, 500), new TextLengthValidator(QuestionType.ESSAY, 20_000));
        Map<QuestionType, String> valid = Map.of(QuestionType.MULTIPLE_CHOICE, "C",
                QuestionType.SHORT_TEXT, "ответ", QuestionType.ESSAY, "эссе");
        for (AnswerValidator v : all) {
            v.validate(new Answer("Q", valid.get(v.supports())));
            for (String bad : new String[] {null, "x".repeat(20_001), "AB"}) {
                try {
                    v.validate(new Answer("Q", bad));
                } catch (SubmissionRejectedException e) {
                    check(e.reason() == RejectionReason.INVALID_ANSWER, "только INVALID_ANSWER");
                }
            }
        }
        check(true, "любой валидатор подставляется вместо другого без неожиданных исключений");
    }

    static void decoratedRepositoryIsSubstitutable() {
        AuditingSubmissionRepository audited = new AuditingSubmissionRepository(new InMemorySubmissionRepository());
        Fixture f = new Fixture(Instant.parse("2026-12-10T09:40:00Z"), audited);
        check(f.controller.submit(req(new Answer("Q2", "B"))).status() == 201, "работает с декоратором");
        check(f.controller.submit(req(new Answer("Q2", "B"))).status() == 409, "и контракт ALREADY_SUBMITTED сохраняется");
        check(audited.savedCount() == 1, "декоратор посчитал одно сохранение");
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            System.err.println("ПРОВАЛ: " + message);
            System.exit(1);
        }
        passed++;
    }
}
