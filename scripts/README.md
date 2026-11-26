# Demo data

`demo-seed.sql` adds 24 example members (aarav_films, meera.nair, riya.reviews, ...) with
profiles, movie lists, statuses, favorites and scores spread over the last month, so the
profile dashboards and the Members page have something to show.

- Email: `<username>@example.com` (you can also log in with just the username)
- Password for every demo account: `1234567890`

Load it after starting the app once (so Hibernate has created the tables):

```
psql -U postgres -h localhost -d postgres -f scripts/demo-seed.sql
```

Running it again resets those 24 accounts. Other accounts are not touched.
