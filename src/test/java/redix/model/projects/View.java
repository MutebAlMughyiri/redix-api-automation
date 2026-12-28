// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.model.projects;

import java.util.List;

/** A project as the API answers it: its projects.View, whichever route answered (findings row 272). */
public record View(
        String id,

        String name,

        String startDate,

        String status,

        String rejectionReason,

        String description,

        String location,

        List<Unit> units,

        List<String> permissions,

        String roleName,

        Boolean isInactive,

        String timeZone,

        Integer utcOffsetMinutes,

        List<String> unseenTables,

        String capitalItemId,

        String distributionsItemId,
        String salesItemId,
        Boolean sells) {

    public record Unit(
            String id,

            String name) {
    }
}
