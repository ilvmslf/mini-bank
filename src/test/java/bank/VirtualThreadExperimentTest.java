
package bank;

import bank.concurrency.pool.VirtualThreadExperiment;
import bank.concurrency.pool.VirtualThreadExperiment.ExperimentResult;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class VirtualThreadExperimentTest {

    @Test
    void fixedPoolCompletesAllTasks()
            throws Exception {

        ExperimentResult result =
                VirtualThreadExperiment.runExperiment(
                        "fixed",
                        100,
                        10,
                        4
                );

        assertEquals("fixed", result.mode());
        assertEquals(100, result.tasks());
        assertEquals(100, result.completed());

        assertTrue(
                result.uniqueWorkers() >= 1
        );

        assertTrue(
                result.uniqueWorkers() <= 4
        );

        assertTrue(result.milliseconds() >= 0);
        assertTrue(result.terminated());
    }

    @Test
    void virtualThreadsCompleteAllTasks()
            throws Exception {

        ExperimentResult result =
                VirtualThreadExperiment.runExperiment(
                        "virtual",
                        100,
                        10,
                        4
                );

        assertEquals("virtual", result.mode());
        assertEquals(100, result.tasks());
        assertEquals(100, result.completed());

        // Executor создаёт отдельный виртуальный
        // поток для каждой отправленной задачи.
        assertEquals(
                100,
                result.uniqueWorkers()
        );

        assertTrue(result.milliseconds() >= 0);
        assertTrue(result.terminated());
    }

    @Test
    void invalidModeIsRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> VirtualThreadExperiment.runExperiment(
                        "unknown",
                        100,
                        10,
                        4
                )
        );
    }

    @Test
    void invalidParametersAreRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> VirtualThreadExperiment.runExperiment(
                        "fixed",
                        0,
                        10,
                        4
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> VirtualThreadExperiment.runExperiment(
                        "virtual",
                        100,
                        -1,
                        4
                )
        );
    }
}
