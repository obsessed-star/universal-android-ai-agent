# Local perception experiment

Run `python scripts/evaluate_local_perception.py --model orbit-centroids.json` with Pillow installed. The program generates four synthetic screen layouts, trains small image centroids on three themes and holds out the fourth theme and different seeds.

The experiment classified 240 of 240 synthetic screens. The majority-class baseline was 25%. Median desktop prediction time was about 0.10 ms. This measures synthetic template separation. Android screenshot accuracy, object detection, energy and device latency remain unmeasured.

Before runtime use, collect consented and redacted samples from owned fixtures and split by app, device and workflow. Include unknown screens, OCR failures and overlays. Add runtime model assistance only after measuring its reliability. Saved Settings workflows continue to use direct Android observations.
