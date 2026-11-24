package com.uwalumni.seansand.nnfp

import java.time.LocalDate

class Constants {
    // Year from March-to-February...55 means 55 days into the next year.
    // Note this calculation needs to match the one in nnfp.gtpl.
    static int currentSeasonYear() {
        return LocalDate.now().minusDays(55).year
    }

    static final Integer YEAR = currentSeasonYear()
}
