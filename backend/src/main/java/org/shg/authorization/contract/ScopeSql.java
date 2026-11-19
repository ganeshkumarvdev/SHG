package org.shg.authorization.contract;

/** Trusted query fragments only. Aliases/parameter names are never accepted from HTTP input. */
public final class ScopeSql {
    private ScopeSql() { }
    public static final String TREE = """
            WITH RECURSIVE geography_paths AS (
                SELECT id AS ancestor_id, id AS descendant_id, ARRAY[id] AS path FROM geographical_units
                UNION ALL
                SELECT p.ancestor_id, child.id, p.path || child.id
                  FROM geography_paths p JOIN geographical_units child ON child.parent_id = p.descendant_id
                 WHERE NOT child.id = ANY(p.path)
            )
            """;

    public static String group(String alias, String permissionParameter) {
        trusted(alias); trusted(permissionParameter);
        return """
                EXISTS (
                  SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id AND r.enabled
                  JOIN role_permissions rp ON rp.role_id = r.id
                  WHERE ur.user_id = :actorId AND ur.revoked_at IS NULL AND rp.permission_code = :%s
                    AND ur.valid_from <= :now AND (ur.valid_to IS NULL OR ur.valid_to > :now)
                    AND (
                      EXISTS (SELECT 1 FROM user_organization_assignments s WHERE s.user_role_id = ur.id
                        AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now))
                      OR EXISTS (SELECT 1 FROM user_group_assignments s WHERE s.user_role_id = ur.id AND s.group_id = %s.id
                        AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now))
                      OR EXISTS (SELECT 1 FROM user_geography_assignments s WHERE s.user_role_id = ur.id
                        AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now)
                        AND (s.geographical_unit_id = %s.village_id OR (s.include_descendants AND EXISTS (
                          SELECT 1 FROM geography_paths p WHERE p.ancestor_id = s.geographical_unit_id AND p.descendant_id = %s.village_id))))
                    )
                )
                """.formatted(permissionParameter, alias, alias, alias);
    }

    public static String geography(String alias) {
        trusted(alias);
        return """
                EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id AND r.enabled
                  JOIN role_permissions rp ON rp.role_id = r.id
                  WHERE ur.user_id = :actorId AND ur.revoked_at IS NULL
                    AND rp.permission_code IN ('GEOGRAPHY_MANAGE','GROUP_VIEW','GROUP_CREATE','MEMBER_VIEW')
                    AND ur.valid_from <= :now AND (ur.valid_to IS NULL OR ur.valid_to > :now)
                    AND (
                      EXISTS (SELECT 1 FROM user_organization_assignments s WHERE s.user_role_id = ur.id
                        AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now))
                      OR EXISTS (SELECT 1 FROM user_group_assignments s JOIN shg_groups sg ON sg.id = s.group_id
                        JOIN geography_paths p ON p.descendant_id = sg.village_id AND p.ancestor_id = %s.id
                        WHERE s.user_role_id = ur.id AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now))
                      OR EXISTS (SELECT 1 FROM user_geography_assignments s WHERE s.user_role_id = ur.id
                        AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now)
                        AND (EXISTS (SELECT 1 FROM geography_paths p WHERE p.ancestor_id = %s.id AND p.descendant_id = s.geographical_unit_id)
                          OR (s.include_descendants AND EXISTS (SELECT 1 FROM geography_paths p
                            WHERE p.ancestor_id = s.geographical_unit_id AND p.descendant_id = %s.id))))
                    ))
                """.formatted(alias, alias, alias);
    }
    private static void trusted(String name) {
        if (!name.matches("[a-zA-Z][a-zA-Z0-9_]*")) { throw new IllegalArgumentException("Invalid internal SQL identifier"); }
    }
}
