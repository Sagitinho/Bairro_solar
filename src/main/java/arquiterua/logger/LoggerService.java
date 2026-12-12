package arquiterua.logger;

import arquiterua.common.*;

class LoggerCommand extends EventCommand { LoggerCommand(Db db) { super(db); } }
class LoggerQuery extends EventQuery { LoggerQuery(Db db) { super(db); } }

class LoggerListener {
    LoggerListener(EventBroker broker, Db db, LoggerCommand command) {
        broker.subscribe("logger", Events.RELATO_RECEBIDO, new IdempotentConsumer(db, e -> {
            command.save(e);
            System.out.println("relato saved: " + e);
        }));
    }
}

public final class LoggerService {
    private LoggerService() {}

    public static void start() {
        Db db = Config.openDb("logger");
        new LoggerListener(RabbitBroker.fromEnv(), db, new LoggerCommand(db));
        System.out.println("logger service running");
    }
}
