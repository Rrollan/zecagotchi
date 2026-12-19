"""Offline contract tests. Never touch an external wallet or paid API."""
import json
import unittest
from unittest.mock import Mock, patch

import service
from bonus import LocalBook


class CheckoutTests(unittest.TestCase):
    def setUp(self):
        self.pool = "ironwood"
        self.chain = dict(chain="test", initialblockdownload=False, headers=30, blocks=29)
        self.incoming = []
        self.idx = 1
        self.provider = Mock(wraps=LocalBook())
        self.provider.source = "local"
        self.shop = service.Shop(":memory:", self.wallet, self.provider)
        self.addCleanup(self.shop.db.close)
        self.id = self.shop.new(2)["id"]
        self.receive = dict(pool=self.pool, category="receive", status="mined", confirmations=1,
                            change=False, amountZat=100000, diversifier_index=self.idx,
                            memoStr="PIP-"+self.id[:12], txid="8"*64)

    def wallet(self, method, params):
        if method == "getblockchaininfo":
            return self.chain
        if method == "z_getaddressforaccount":
            self.assertEqual([0, ["orchard"]], params)
            return dict(address="utest1mock"+str(self.idx), receiver_types=["orchard"],
                        diversifier_index=self.idx)
        self.assertEqual("z_listtransactions", method)
        return self.incoming

    def check(self):
        return self.shop.check(self.id)["state"]

    def test_reject_wrong_network_or_lag(self):
        for change in (dict(chain="main"),dict(initialblockdownload=True),dict(headers=100)):
            with self.subTest(change=change), patch.dict(self.chain,change):
                with self.assertRaises(RuntimeError):
                    self.check()

    def test_invalid_theme_or_unknown_order(self):
        for theme in (-1,3,True,"1"):
            with self.assertRaises(ValueError):
                self.shop.new(theme)
        with self.assertRaises(ValueError):
            self.shop.check("b"*48)

    def test_misrouted_and_partial_notes_do_not_unlock(self):
        for k,v in dict(pool="transparent", category="send", change=True, amountZat=99999,
                        diversifier_index=0, memoStr="PIP-other", txid="bogus").items():
            with self.subTest(field=k):
                self.incoming=[dict(self.receive, **{k:v})]
                self.assertEqual("waiting", self.check())
        self.provider.start.assert_not_called()

    def test_confirm_then_reopen_with_both_shielded_pools(self):
        for pool in ("ironwood","orchard"):
            self.incoming=[dict(self.receive,pool=pool,confirmations=0,status="pending")]
            self.assertEqual("confirming",self.check())
            self.provider.start.assert_not_called()
            self.incoming=[dict(self.receive,pool=pool)]
            self.assertEqual("ready",self.check())
            self.incoming=[]
            self.assertEqual("ready",self.check())
            self.provider.start.assert_called_once_with(2)
            self.provider.result.assert_called_once_with("2")
            self.provider.reset_mock()
            self.idx+=1
            self.id=self.shop.new(2)["id"]
            self.receive.update(diversifier_index=self.idx,memoStr="PIP-"+self.id[:12],txid="7"*64)

    def test_job_is_polled_without_duplicate_orders(self):
        self.incoming=[self.receive]
        self.provider.result.side_effect=[None,LocalBook().result("1")]
        self.assertEqual("paid",self.check())
        self.assertEqual("ready",self.check())
        self.provider.start.assert_called_once()

    def test_ambiguous_charge_is_not_retried(self):
        self.incoming=[self.receive]
        self.provider.start.side_effect=TimeoutError()
        with self.assertRaises(TimeoutError):
            self.check()
        self.assertEqual("paid",self.check())
        self.provider.start.assert_called_once()
        self.provider.result.assert_not_called()

    def test_no_silent_switch_to_paid_provider(self):
        self.incoming=[self.receive]
        self.provider.source="overpay"
        with self.assertRaises(RuntimeError):
            self.check()
        self.provider.start.assert_not_called()

    def test_provider_reads_order_and_delivery_from_data(self):
        example=LocalBook().result(1)
        with patch.object(service,"call",side_effect=[{"data":{"id":"test-order"}},
            {"data":{"id":"test-order","delivered_content":json.dumps({"description":json.dumps(example),"error":False})}}]) as api:
            worker=service.Overpay("mock-only")
            self.assertEqual(example,worker.result(worker.start(1, "b"*32)))
            payload=api.call_args_list[0].args[-1]
            self.assertEqual(10,payload["authorization_cents"])
            self.assertNotIn(self.id,str(payload))
            self.assertNotIn("utest1",str(payload))

    def test_lost_create_response_recovers_with_only_read_requests(self):
        self.shop.provider = service.Overpay("mock-only")
        self.idx += 1
        self.id = self.shop.new(1)["id"]
        self.incoming = [dict(self.receive, diversifier_index=self.idx, memoStr="PIP-"+self.id[:12])]
        example = LocalBook().result(1)
        with patch.object(service, "call", side_effect=TimeoutError()) as api:
            with self.assertRaises(TimeoutError):
                self.check()
            body = api.call_args.args[2]
            session = body["client_session_id"]
            self.assertNotIn(self.id, str(body))
            self.assertNotIn(self.incoming[0]["memoStr"], str(body))
            item = dict(id="only-order", client_session_id=session, listing={"id":service.LISTING})
            delivered = dict(item, delivered_content=json.dumps({"description":json.dumps(example)}))
            api.side_effect = [{"data":[]}, {"data":[item]}, {"data":delivered}]
            self.assertEqual("paid", self.check())
            self.assertEqual("ready", self.check())
            self.assertEqual("ready", self.check())
            self.assertEqual(4, api.call_count)
            self.assertIn("client_session_id=" + session, api.call_args_list[1].args[0])
            for request in api.call_args_list[1:]:
                self.assertEqual(2, len(request.args))
                self.assertFalse(request.kwargs)

    def test_provider_recovery_requires_one_match(self):
        worker = service.Overpay("mock-only")
        session = "b"*32
        item = dict(id="order", client_session_id=session, listing={"id":service.LISTING})
        for results in ([item,item], [dict(item, client_session_id="another")],
                        [dict(item, listing={"id":"other"})], [dict(item, id="../other")]):
            with patch.object(service, "call", return_value={"data":results}):
                with self.assertRaises(ValueError):
                    worker.recover(session)

    def test_provider_waits_for_delivery_and_rejects_unrelated_orders(self):
        with patch.object(service, "call", side_effect=[
                {"data": {"id": "same", "delivered_content": None}},
                {"data": {"id": "different"}}]):
            worker = service.Overpay("mock-only")
            self.assertIsNone(worker.result("same"))
            with self.assertRaises(ValueError):
                worker.result("same")

    def test_incomplete_or_misleading_story(self):
        for change in ({"title":"https://bad.invalid"},{"chapters":[]},{"endings":"abcd"}):
            with self.assertRaises(ValueError):
                service.validate(dict(LocalBook().result("0"),**change))

    def test_personalized_prompt_is_closed_to_free_text(self):
        with patch.object(service, "call", return_value={"data":{"id":"mock-job"}}) as send:
            service.Overpay("dummy").start(1, "f"*32, [2, 1, 3, 2])
            prompt = json.loads(send.call_args.args[-1]["buyer_note"])["prompt"]
            for part in ("happy scout", "Mango the crab", "hummed a tune"):
                self.assertIn(part, prompt)
        for game in ([0,0,0,3], [True,0,0,0], "note", ["private",0,0,0], [1,1,0], [0,-1,1,0]):
            with self.assertRaises(ValueError):
                self.shop.new(0,game)
