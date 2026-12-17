UPDATE affiliate_participations p
JOIN offer_campaigns c ON c.id = p.campaign_id
SET p.active = FALSE
WHERE p.active = TRUE
  AND c.status IN ('PAUSED', 'ENDED');
