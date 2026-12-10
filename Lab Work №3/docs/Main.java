package ru.district.testing.delivery;

import ru.district.testing.delivery.api.ApiResponse;
import ru.district.testing.delivery.api.SubmitRequest;
import ru.district.testing.delivery.api.TestSessionController;
import ru.district.testing.delivery.application.SubmissionService;
import ru.district.testing.delivery.domain.Answer;
import ru.district.testing.delivery.domain.AnswerValidation;
import ru.district.testing.delivery.domain.CenterDeviceValidator;
import ru.district.testing.delivery.domain.ChoiceAnswerValidator;
import ru.district.testing.delivery.domain.Question;
import ru.district.testing.delivery.domain.QuestionType;
import ru.district.testing.delivery.domain.SessionStatus;
import ru.district.testing.delivery.domain.TestDefinition;
import ru.district.testing.delivery.domain.TestSession;
import ru.district.testing.delivery.domain.TextLengthValidator;
import ru.district.testing.delivery.infrastructure.ConsoleEventPublisher;
import ru.district.testing.delivery.infrastructure.InMemoryAnswerDraftRepository;
import ru.district.testing.delivery.infrastructure.InMemoryRegisteredDeviceRepository;
import ru.district.testing.delivery.infrastructure.InMemorySubmissionRepository;
import ru.district.testing.delivery.infrastructure.InMemoryTestDefinitionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Composition root: единственное место, где реализации связываются с интерфейсами (DIP). */
public final class Main {
    public static void main(String[] args) {
        Instant start = Instant.parse("2026-12-10T09:00:00Z");
        Clock clock = Clock.fixed(start.plus(Duration.ofMinutes(40)), ZoneOffset.UTC);

        TestDefinition test = new TestDefinition("T-7A", Duration.ofMinutes(45), Map.of(
                "Q1", new Question("Q1", QuestionType.MULTIPLE_CHOICE),
                "Q2", new Question("Q2", QuestionType.SHORT_TEXT),
                "Q3", new Question("Q3", QuestionType.ESSAY)));

        InMemoryAnswerDraftRepository sessions = new InMemoryAnswerDraftRepository();
        sessions.save(new TestSession("S-1", "T-7A", "student-1", start, SessionStatus.IN_PROGRESS,
                List.of(new Answer("Q1", "B"))));
        sessions.save(new TestSession("S-2", "T-7A", "student-2", start, SessionStatus.IN_PROGRESS, List.of()));

        SubmissionService service = new SubmissionService(
                sessions, sessions,
                new InMemoryTestDefinitionRepository(Map.of("T-7A", test)),
                new InMemorySubmissionRepository(),
                new ConsoleEventPublisher(),
                new AnswerValidation(List.of(
                        new ChoiceAnswerValidator(),
                        new TextLengthValidator(QuestionType.SHORT_TEXT, 500),
                        new TextLengthValidator(QuestionType.ESSAY, 20_000))),
                clock, () -> UUID.randomUUID().toString().substring(0, 8));
        TestSessionController controller = new TestSessionController(
                new CenterDeviceValidator(new InMemoryRegisteredDeviceRepository(Set.of("PC-101"))), service);

        List<Answer> answers = List.of(new Answer("Q2", "Фотосинтез"), new Answer("Q3", "Эссе про..."));
        run("1. Успешная отправка (Q1 берётся из черновика)",
                controller, new SubmitRequest("S-1", "PC-101", answers));
        run("2. Повторная отправка той же сессии",
                controller, new SubmitRequest("S-1", "PC-101", answers));
        run("3. Устройство не из центра тестирования",
                controller, new SubmitRequest("S-2", "HOME-LAPTOP", answers));
        run("4. Неизвестная сессия",
                controller, new SubmitRequest("S-404", "PC-101", answers));
        run("5. Ответ на вопрос не из этого теста",
                controller, new SubmitRequest("S-2", "PC-101", List.of(new Answer("Q99", "A"))));
        run("6. Некорректный ответ (два варианта сразу)",
                controller, new SubmitRequest("S-2", "PC-101", List.of(new Answer("Q1", "AB"))));
    }

    private static void run(String title, TestSessionController controller, SubmitRequest request) {
        System.out.println(title);
        ApiResponse response = controller.submit(request);
        System.out.println("  -> " + response);
    }
}
