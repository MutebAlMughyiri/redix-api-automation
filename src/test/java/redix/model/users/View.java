// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.model.users;

import java.util.List;

/** A person as the API answers them: its users.View (findings row 272). */
public record View(
        String id,

        String displayName,

        String mobile,

        String email,

        String lastSeenAt,

        List<ProjectView> projects) {

    public record ProjectView(
            String projectId,

            List<String> permissions,

            String roleName,

            Boolean isInactive,

            List<String> unseenTables) {
    }
}
