// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.model.users;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.List;

/** A person as a manager adds them: the API's users.NewPerson; only the email when an account holds it. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
public class NewPerson {
    private String email;

    private String displayName;

    private String mobile;

    private List<String> permissions;

    private String roleName;

    private List<String> unseenTableIds;
}
