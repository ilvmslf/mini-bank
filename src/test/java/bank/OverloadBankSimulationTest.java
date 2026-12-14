
package bank;

import bank.concurrency.pool.OverloadBankSimulation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class OverloadBankSimulationTest {

    @Test
    void boundedExecutorRejectsExcessRequests()
            throws InterruptedException {

        // Act
        OverloadBankSimulation.Report report =
                OverloadBankSimulation.runExperiment();

        // Assert
        assertEquals(
                1200,
                report.received()
        );

        // Четыре worker заняты вспомогательными задачами.
        // В очереди помещаются только 8 банковских заявок.
        assertEquals(
                8,
                report.accepted()
        );

        assertEquals(
                1192,
                report.overloadRejected()
        );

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

        assertEquals(
                report.received(),
                report.successful()
                        + report.businessRejected()
                        + report.technicalErrors()
                        + report.overloadRejected()
        );

        assertEquals(
                500_000,
                report.initialTotal()
        );

        assertEquals(
                report.initialTotal(),
                report.finalTotal()
        );

        assertTrue(
                report.executorStopped()
        );
    }
}
