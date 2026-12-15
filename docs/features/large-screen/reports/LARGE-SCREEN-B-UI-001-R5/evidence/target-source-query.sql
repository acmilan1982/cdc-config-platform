set pagesize 0 linesize 1000 feedback off heading off trimspool on
select DATA_SOURCE_ID || '|' || NVL(DATA_SOURCE_ORG,'<NULL>') || '|' || NVL(DATA_SOURCE_NAME,'<NULL>') || '|' || DATA_SOURCE_CATEGORY || '|' || FG_ACTIVE from CDC_DATA_SOURCE where lower(DATA_SOURCE_CATEGORY)='target' order by DATA_SOURCE_ID;
select 'SUMMARY|target_count=' || count(*) || '|blank_org_target=' || sum(case when DATA_SOURCE_ORG is null or trim(DATA_SOURCE_ORG) is null then 1 else 0 end) from CDC_DATA_SOURCE where lower(DATA_SOURCE_CATEGORY)='target';
exit;
