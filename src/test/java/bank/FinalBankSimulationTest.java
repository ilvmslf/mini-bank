
package bank;

import bank.concurrency.pool.FinalBankSimulation;
import bank.concurrency.pool.FinalBankSimulation.FinalReport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class FinalBankSimulationTest {

    @Test
    void simulationCompletesAndReleasesResources()
            throws Exception {

        FinalReport report =
                FinalBankSimulation.runExperiment();

        // Все 1200 заявок получили итоговый учёт.
        assertEquals(1200, report.received());

        assertEquals(
                report.received(),
                report.accepted() + report.overloadRejected()
        );

        // Каждая принятая заявка завершена.
        assertEquals(
                report.accepted(),
                report.completed()
        );

        assertEquals(
                report.accepted(),
                report.successful()
                        + report.businessRejected()
                        + report.technicalErrors()
        );

        assertTrue(report.allRequestsAccounted());

        // В демонстрации четыре worker заняты,
        // очередь принимает восемь заявок.
        assertEquals(8, report.accepted());
        assertEquals(1192, report.overloadRejected());

        // Среди обработанных есть ошибочные заявки.
        assertTrue(report.businessRejected() > 0);

        // Денежный инвариант не нарушен.
        assertEquals(500_000, report.initialTotal());
        assertEquals(
                report.initialTotal(),
                report.finalTotal()
        );

        assertTrue(report.invariantOk());

        // Монитор успел хотя бы одну проверку.
        assertTrue(report.monitorChecks() >= 1);
        assertEquals(0, report.monitorViolations());

        // Все ресурсы освобождены.
        assertTrue(report.workerStopped());
        assertTrue(report.schedulerStopped());
        assertTrue(report.reportExecutorStopped());
        assertTrue(report.allExecutorsStopped());

        // Асинхронный отчёт сформирован.
        assertTrue(report.reportComplete());
    }
}
