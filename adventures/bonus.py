"""Original bonus chapter for an explicitly selected developer testnet server."""
class LocalBook:
    source = "local"

    def start(self, theme):
        return str(theme)

    def result(self, order):
        setting = ("the lost island", "a moonlit cove", "the rain forest")[int(order)]
        return {
            "title": "The invisible post",
            "chapters": [
                {"line": f"A bottle washes up in {setting}. The seal reads FOR THE LAST FIREFLY. Pip knows two ways to find her in the dark.",
                 "paths": ["Follow the sparks", "Listen for wings"]},
                {"line": "The sparks spell out a question. “Can I send a letter without telling the entire beach where I live?”",
                 "paths": ["Use a secret code", "Send a sealed note"]},
                {"line": "The wings belong to a very loud seagull. He offers to shout the letter from the lighthouse.",
                 "paths": ["Whisper instead", "Ask for a ride"]},
            ],
            "endings": [
                "Only the firefly knows how to read the flashes. She blinks back a little green heart. Pip glows all the way home.",
                "The firefly opens the note under a leaf. Inside is a map of the night sky with a brand new star named after her.",
                "Pip whispers a meeting place. The gull brings the firefly to the bottle. She reads her letter in peace.",
                "They fly above the waves. Pip delivers the sealed bottle in person. The gull gets a postcard of his very own.",
            ],
        }
