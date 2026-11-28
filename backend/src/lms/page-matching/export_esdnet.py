"""Export the official UHDM ESDNet checkpoint for the optional worker branch."""

import argparse
import importlib.util
from pathlib import Path

import torch


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("architecture", type=Path, help="model/nets.py from CVMI-Lab/UHDM")
    parser.add_argument("checkpoint", type=Path, help="Official UHDM uhdm_checkpoint.pth")
    parser.add_argument("output", type=Path, help="TorchScript destination, e.g. esdnet.pt")
    args = parser.parse_args()

    specification = importlib.util.spec_from_file_location("uhdm_esdnet", args.architecture)
    module = importlib.util.module_from_spec(specification)
    specification.loader.exec_module(module)
    model = module.my_model(en_feature_num=48, en_inter_num=32, de_feature_num=64, de_inter_num=32,
                            sam_number=1).eval()
    model.load_state_dict(torch.load(args.checkpoint, map_location="cpu", weights_only=True))
    torch.set_num_threads(2)
    with torch.no_grad():
        model = torch.jit.trace(model, torch.zeros(1, 3, 64, 64),
                                check_inputs=[(torch.zeros(1, 3, 96, 128),)])
        model.save(str(args.output))


if __name__ == "__main__":
    main()
