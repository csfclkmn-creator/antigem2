# The night train

At six the conductor opened a window. The first passenger to see the lake wrote the time in a blue notebook and passed it across the aisle.

At six the conductor opened a window. The first passenger to see the lake wrote the time in a blue notebook and passed it across the aisle.

## Platform notes

Keep **the blue notebook** beside `carriage_07`. Match the station names before folding the map.

- North platform
  - [x] Count the bags
  - [ ] Check the lantern
- South platform

### Names on the tickets

काठमाडौँ · 京都 · مرحباً · שָׁלוֹם · café · café · 👩🏽‍💻 · 🏳️‍🌈

> The last two tickets used different spellings for the same station.

#### Departures

| Station | Track | Destination | Arrival instructions |
| --- | ---: | --- | --- |
| Lakeside | 2 | North junction | Walk along the covered platform |
| Mill Lane | 11 | Old city | Change at the bell tower |

##### Route key

```kotlin
val stops = listOf("Lakeside", "Mill Lane", "North junction", "Bell tower", "Old city", "京都", "🌉")
val next = stops.filter { name -> name != "Mill Lane" }
```

###### Signals

1. **████ 01 · North**
2. ░░░░ 02 · South
3. **████ 03 · North**
4. ░░░░ 04 · South
5. **████ 05 · North**
6. ░░░░ 06 · South
7. **████ 07 · North**
8. ░░░░ 08 · South
9. **████ 09 · North**
10. ░░░░ 10 · South
11. **████ 11 · North**
12. ░░░░ 12 · South
13. **████ 13 · North**
14. ░░░░ 14 · South
15. **████ 15 · North**
16. ░░░░ 16 · South
17. **████ 17 · North**
18. ░░░░ 18 · South
19. **████ 19 · North**
20. ░░░░ 20 · South
21. **████ 21 · North**
22. ░░░░ 22 · South
23. **████ 23 · North**
24. ░░░░ 24 · South
25. **████ 25 · North**
26. ░░░░ 26 · South
27. **████ 27 · North**
28. ░░░░ 28 · South
29. **████ 29 · North**
30. ░░░░ 30 · South
31. **████ 31 · North**
32. ░░░░ 32 · South
33. **████ 33 · North**
34. ░░░░ 34 · South
35. **████ 35 · North**
36. ░░░░ 36 · South
37. **████ 37 · North**
38. ░░░░ 38 · South
39. **████ 39 · North**
40. ░░░░ 40 · South

---

The train reached the lake at 06:42.
