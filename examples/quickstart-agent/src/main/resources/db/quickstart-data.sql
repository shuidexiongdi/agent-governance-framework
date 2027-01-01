-- 新场景 demo 数据：演示租户与 Agent/Skill 权限基线（H2）
MERGE INTO acl_user_role (tenant_id, user_id, role) KEY(tenant_id, user_id, role)
VALUES ('tenant-a', 'demo-user', 'QC');
MERGE INTO acl_user_role (tenant_id, user_id, role) KEY(tenant_id, user_id, role)
VALUES ('tenant-a', 'compliance-officer', 'COMPLIANCE');

MERGE INTO acl_agent_policy (tenant_id, agent_id, mode) KEY(tenant_id, agent_id)
VALUES ('tenant-a', 'quickstart-agent', 'NONE');

MERGE INTO acl_skill_policy (tenant_id, agent_id, skill_id, mode) KEY(tenant_id, agent_id, skill_id)
VALUES ('tenant-a', 'quickstart-agent', 'demo.echo', 'NONE');
MERGE INTO acl_skill_policy (tenant_id, agent_id, skill_id, mode) KEY(tenant_id, agent_id, skill_id)
VALUES ('tenant-a', 'quickstart-agent', 'demo.close_case', 'NONE');
