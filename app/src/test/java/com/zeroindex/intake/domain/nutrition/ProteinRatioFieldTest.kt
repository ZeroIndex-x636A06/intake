package com.zeroindex.intake.domain.nutrition

import org.junit.Assert.assertEquals
import org.junit.Test

class ProteinRatioFieldTest {
    @Test fun handTargetsShowTheEffectiveRatioNotTheStoredOne() {
        // 170 g at 87.0 kg is 1.954, the stored setting is 1.9.
        assertEquals(ProteinRatioField.FromTarget("1.95"), ProteinRatioField.decide(false, 170, 87.0, 1.9))
    }

    @Test fun autoTargetsAreEditableAndQuoteADifferentEffectiveRatio() {
        assertEquals(ProteinRatioField.Editable("Your target works out to 1.95 g per kg."), ProteinRatioField.decide(true, 170, 87.0, 1.9))
        assertEquals(ProteinRatioField.Editable(null), ProteinRatioField.decide(true, 174, 87.0, 2.0))
    }

    @Test fun withoutTargetOrWeightTheStoredRatioIsEditable() {
        assertEquals(ProteinRatioField.Editable(null), ProteinRatioField.decide(false, null, 87.0, 1.9))
        assertEquals(ProteinRatioField.Editable(null), ProteinRatioField.decide(false, 170, null, 1.9))
    }
}
