UPDATE affiliate_participations p
SET active = FALSE
FROM offer_campaigns c
WHERE c.id = p.campaign_id
  AND p.active = TRUE
  AND c.status IN ('PAUSED', 'ENDED');
