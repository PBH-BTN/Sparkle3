-- Serialize concurrent daily category point updates per (user_id, point_day) and lock categories
-- in deterministic order to eliminate PostgreSQL deadlocks during INSERT ... ON CONFLICT DO NOTHING.
CREATE OR REPLACE FUNCTION public.sparkle_apply_point_categories(
    p_user_id BIGINT,
    p_point_day DATE,
    p_items JSONB
) RETURNS TABLE(result_category TEXT, result_points BIGINT)
LANGUAGE plpgsql
AS $$
DECLARE
    item JSONB;
    v_category TEXT;
    v_requested BIGINT;
    v_cap BIGINT;
    previous_awarded BIGINT;
    next_awarded BIGINT;
BEGIN
    PERFORM pg_advisory_xact_lock(
        hashtextextended('sparkle:pdc:' || p_user_id::text || ':' || p_point_day::text, 0)
    );

    FOR item IN
        SELECT value
        FROM jsonb_array_elements(p_items)
        ORDER BY value ->> 'category'
    LOOP
        v_category := item ->> 'category';
        v_requested := COALESCE((item ->> 'points')::BIGINT, 0);
        v_cap := CASE
            WHEN item ? 'cap' AND item ->> 'cap' IS NOT NULL
                THEN (item ->> 'cap')::BIGINT
            ELSE NULL
        END;
        IF v_category IS NULL OR v_requested <= 0 THEN
            CONTINUE;
        END IF;

        INSERT INTO public.point_daily_category (
            user_id, point_day, category, awarded, updated_at
        )
        VALUES (p_user_id, p_point_day, v_category, 0, NOW())
        ON CONFLICT (user_id, point_day, category) DO NOTHING;

        SELECT pdc.awarded
        INTO previous_awarded
        FROM public.point_daily_category pdc
        WHERE pdc.user_id = p_user_id
          AND pdc.point_day = p_point_day
          AND pdc.category = v_category
        FOR UPDATE;

        next_awarded := previous_awarded + v_requested;
        IF v_cap IS NOT NULL THEN
            next_awarded := LEAST(v_cap, next_awarded);
        END IF;

        IF next_awarded > previous_awarded THEN
            UPDATE public.point_daily_category pdc
            SET awarded = next_awarded,
                updated_at = NOW()
            WHERE pdc.user_id = p_user_id
              AND pdc.point_day = p_point_day
              AND pdc.category = v_category;
        END IF;

        result_category := v_category;
        result_points := GREATEST(0, next_awarded - previous_awarded);
        RETURN NEXT;
    END LOOP;
END;
$$;
