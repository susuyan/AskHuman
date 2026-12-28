package com.naituw.humaninloop.app

import androidx.compose.runtime.saveable.SaverScope
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.feature.todos.TodoRefTarget
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.naituw.humaninloop.design.R as DesignR

class AskHumanAppTest {
    @Test
    fun todoSheetRestoresDeepLinksAndPreferredMacUsingOnlyStrings() {
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any) = value is String
        }
        with(TodoRefTargetSaver) {
            assertNull(scope.save(null))
            for (mac in listOf(null, "mac-1")) {
                val target = TodoRefTarget("askhuman://todo/1234", mac)
                assertEquals(target, restore(requireNotNull(scope.save(target))))
            }
        }
    }

    @Test
    fun sessionEditFailuresUseLocalizedReasonsAndNeverExposeBackendText() {
        assertEquals(
            DesignR.string.the_computer_is_offline_try_again_when_it_is_back,
            sessionEditFailureRes(BackendException.MacOffline()),
        )
        assertEquals(
            DesignR.string.this_computer_is_no_longer_paired,
            sessionEditFailureRes(BackendException.UnknownMac()),
        )
        assertEquals(
            DesignR.string.the_computer_did_not_answer_in_time,
            sessionEditFailureRes(BackendException.TimedOut()),
        )
        assertEquals(
            DesignR.string.update_askhuman_on_the_computer_to_edit_marks_and_e19a8e,
            sessionEditFailureRes(BackendException.Rejected("unsupported")),
        )
        assertEquals(
            DesignR.string.the_computer_could_not_save_that,
            sessionEditFailureRes(BackendException.Rejected("other")),
        )
        assertEquals(
            DesignR.string.could_not_save,
            sessionEditFailureRes(IllegalStateException("internal details")),
        )
    }

    @Test(expected = CancellationException::class)
    fun cancellingAnEditDoesNotProduceAnErrorBanner() {
        sessionEditFailureRes(CancellationException())
    }
}
