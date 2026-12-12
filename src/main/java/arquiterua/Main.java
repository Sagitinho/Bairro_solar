package arquiterua;

import arquiterua.common.Config;
import arquiterua.excess.ExcessService;
import arquiterua.house.HouseServiceApp;
import arquiterua.logger.LoggerService;
import arquiterua.operational.OperationalService;
import arquiterua.roof.RoofService;
import arquiterua.simulator.SimulatorService;
import arquiterua.triagem.TriagemService;

public class Main {
    public static void main(String[] args) throws Exception {
        String service = args.length > 0 ? args[0] : Config.env("SERVICE", "");
        switch (service) {
            case "roof" -> RoofService.start();
            case "house" -> HouseServiceApp.start();
            case "excess" -> ExcessService.start();
            case "triagem" -> TriagemService.start();
            case "logger" -> LoggerService.start();
            case "operational" -> OperationalService.start();
            case "simulator" -> SimulatorService.start();
            case "evals" -> TriagemService.runEvals(args.length > 1 ? args[1] : Config.env("MODEL_IMPL", "fake"));
            default -> {
                System.err.println("Usage: roof | house | excess | triagem | logger | operational | simulator | evals [fake|real]");
                System.exit(1);
            }
        }
    }
}