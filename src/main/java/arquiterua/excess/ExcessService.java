package arquiterua.excess;

import arquiterua.common.*;

public final class ExcessService {
    private ExcessService() {}

    public static void start() {
        Db db = Config.openDb("excess");
        EventBroker broker = RabbitBroker.fromEnv();
        ExcessCalcManager manager = new ExcessCalcManager(new ExcessCalc(),
                new ExcessCalcEval(new IdGenerator(db)), new ExcessCalcSender(broker), db);
        new ExcessCalcListener(broker, db,
                new ExcessEventHandler(new ExcessEventCommand(db), new ExcessEventQuery(db), manager, db));
        System.out.println("excess service running");
    }
}