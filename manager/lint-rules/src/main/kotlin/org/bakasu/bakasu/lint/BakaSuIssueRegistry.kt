package org.bakasu.bakasu.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API

class BakaSuIssueRegistry : IssueRegistry() {
    override val issues = listOf(
        SegmentedColumnScopeConditionDetector.ISSUE,
        DirectHorizontalPagerDetector.ISSUE,
        WearBoundaryDetector.ISSUE,
    )

    override val api = CURRENT_API
    override val vendor = Vendor(
        vendorName = "BakaSU",
        identifier = "org.bakasu.bakasu.lint",
        feedbackUrl = "https://github.com/Baka-SU/BakaSU/issues",
    )
}
