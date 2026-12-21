DELETE FROM source_records
WHERE source_type = 'DNS'
  AND UPPER(COALESCE(source_status, '')) IN ('NOT_FOUND', 'TIMEOUT', 'ERROR');

DELETE FROM machines
WHERE id NOT IN (SELECT DISTINCT machine_id FROM source_records);
